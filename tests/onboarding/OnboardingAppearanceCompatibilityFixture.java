package app.exteraless.onboarding;

import java.util.ArrayList;
import java.util.function.BooleanSupplier;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import static app.exteraless.onboarding.OnboardingPreferenceDraft.*;

/** Actual draft, initial read and apply policy. Synthetic settings/theme/font seams. */
public class OnboardingAppearanceCompatibilityFixture {
    private static final List<String> writes=new ArrayList<>();
    static void changed(String key){writes.add(key);}
    private final OnboardingPreferenceDraft draft;
    private OnboardingAppearanceCompatibilityFixture(){draft=readInitial(new Context());}
    // PRODUCTION_FIELDS
    // PRODUCTION_MEMBERS
    static void check(boolean value,String label){if(!value)throw new AssertionError(label+"; writes="+writes);}
    static void exactWrites(String... expected){List<String> actual=new ArrayList<>(writes),want=new ArrayList<>(List.of(expected));Collections.sort(actual);Collections.sort(want);check(actual.equals(want),"exact scheduled fields "+List.of(expected));}
    static void reset(boolean redesigns,boolean expressive,boolean dock,boolean cards,boolean motion,boolean large,int font){
        BuiltInFeatures.values.clear();BuiltInFeatures.values.put(BuiltInFeatures.MATERIALLESS_REDESIGNS,redesigns);BuiltInFeatures.values.put(BuiltInFeatures.EXPRESSIVE_SETTINGS,expressive);
        BuiltInFeatures.values.put(BuiltInFeatures.MATERIAL_MOTION,motion);BuiltInFeatures.values.put(BuiltInFeatures.LARGE_CARDS,large);
        AppearanceConfig.floatingDock.value=dock;ChatCardStyle.cards=cards;InterfaceFonts.family=font;InterfaceFonts.weight=1;InterfaceFonts.result=InterfaceFonts.ApplyResult.APPLIED;
        Theme.active=Theme.day=new Theme.ThemeInfo("custom-light",false);Theme.night=new Theme.ThemeInfo("custom-dark",true);
        Theme.selectedAutoNightType=Theme.AUTO_NIGHT_TYPE_SYSTEM;Theme.dayKey=Theme.day.name;Theme.persistedMode=Theme.selectedAutoNightType;Theme.checkedWrites=0;Theme.legacyWrites=0;MainTabsLayout.hidden=false;BuiltInFeatures.batches=0;writes.clear();
    }
    static void currentAndClassic(){
        reset(true,true,true,false,false,true,3);
        var p=new OnboardingAppearanceCompatibilityFixture();check(p.draft.style==STYLE_EXPRESSIVE&&p.draft.dock&&!p.draft.cards&&!p.draft.motion&&p.draft.large&&p.draft.initialFont==3,"read current stored choices");
        check(!p.draft.hasChanges()&&!p.apply()&&!p.didApplyFail(),"same values need no writes or structural restart");exactWrites();
        check(!p.apply(),"same-instance repeated no-op remains no-op");exactWrites();
        p=new OnboardingAppearanceCompatibilityFixture();p.draft.style=STYLE_CLASSIC;p.draft.dock=false;p.draft.cards=true;p.draft.motion=true;p.draft.large=false;p.draft.font=2;
        check(p.apply()&&!p.didApplyFail(),"Classic removes effective enabled dock with one structural restart");
        exactWrites(BuiltInFeatures.MATERIALLESS_REDESIGNS,"typeface-cache","font-refresh");
        check(!BuiltInFeatures.redesignsEnabled()&&BuiltInFeatures.bool(BuiltInFeatures.EXPRESSIVE_SETTINGS,false)&&AppearanceConfig.floatingDock.Bool()&&!ChatCardStyle.cards&&!BuiltInFeatures.bool(BuiltInFeatures.MATERIAL_MOTION,true)&&BuiltInFeatures.bool(BuiltInFeatures.LARGE_CARDS,false)&&InterfaceFonts.family==3,"Classic must retain all dormant choices");
        check(p.apply(),"repeated Classic completion keeps same restart result");exactWrites(BuiltInFeatures.MATERIALLESS_REDESIGNS,"typeface-cache","font-refresh");
        writes.clear();p=new OnboardingAppearanceCompatibilityFixture();check(p.draft.style==STYLE_CLASSIC&&p.draft.dock&&!p.draft.cards&&!p.draft.motion&&p.draft.large&&p.draft.initialFont==3,"Classic restores raw hidden values, not effective disabled booleans");
        p.draft.dock=false;p.draft.cards=true;p.draft.large=false;p.draft.motion=true;p.draft.font=4;
        check(!p.apply()&&!p.didApplyFail(),"staged hidden-only changes are no-op");exactWrites();
        p=new OnboardingAppearanceCompatibilityFixture();p.draft.style=STYLE_MATERIAL;
        check(p.apply(),"re-enabling existing raw enabled dock requires restart without rewriting dock");
        exactWrites(BuiltInFeatures.MATERIALLESS_REDESIGNS,BuiltInFeatures.EXPRESSIVE_SETTINGS,"typeface-cache","font-refresh");
        check(BuiltInFeatures.redesignsEnabled()&&!BuiltInFeatures.bool(BuiltInFeatures.EXPRESSIVE_SETTINGS,true)&&AppearanceConfig.floatingDock.Bool()&&InterfaceFonts.family==3,"only selected Material style is changed");
    }
    static void enabledChanges(){
        reset(true,false,false,true,true,false,2);var p=new OnboardingAppearanceCompatibilityFixture();
        p.draft.style=STYLE_EXPRESSIVE;p.draft.dock=true;p.draft.cards=false;p.draft.motion=false;p.draft.large=true;p.draft.font=4;
        var existingTheme=Theme.active;int existingAuto=Theme.selectedAutoNightType;
        check(p.apply()&&!p.didApplyFail(),"all enabled appearance changes succeed and effective dock needs restart");
        exactWrites(BuiltInFeatures.MATERIALLESS_REDESIGNS,BuiltInFeatures.EXPRESSIVE_SETTINGS,"typeface-cache","font-refresh","dock","cards",BuiltInFeatures.MATERIAL_MOTION,BuiltInFeatures.LARGE_CARDS,"font:4:1");
        check(BuiltInFeatures.batches==1,"related feature keys written in one checked editor");
        check(Theme.active==existingTheme&&Theme.selectedAutoNightType==existingAuto,"Keep current theme remains untouched even when all other controls change");
        check(InterfaceFonts.family==4&&InterfaceFonts.weight==1,"selected family uses existing stored weight");
        int count=writes.size();check(p.apply()&&!p.didApplyFail()&&writes.size()==count&&BuiltInFeatures.batches==1,"repeated apply cached and never writes again");
        writes.clear();p=new OnboardingAppearanceCompatibilityFixture();p.draft.font=4;p.draft.large=false;
        check(!p.apply(),"same selected font not written, nonstructural cards density changes don't request restart");
        exactWrites(BuiltInFeatures.LARGE_CARDS);
    }
    static void explicitThemes(){
        reset(false,true,true,false,false,true,3);var p=new OnboardingAppearanceCompatibilityFixture();p.draft.theme=THEME_SYSTEM;
        check(!p.apply()&&!p.didApplyFail(),"System theme alone available in Classic with no dock restart");exactWrites("theme-mode","auto-night-check");
        check(Theme.checkedWrites==1&&Theme.legacyWrites==0&&Theme.persistedMode==Theme.AUTO_NIGHT_TYPE_SYSTEM&&Theme.dayKey.equals("custom-light"),"System checked selection writes only auto-night mode and leaves day key");
        check(Theme.selectedAutoNightType==Theme.AUTO_NIGHT_TYPE_SYSTEM,"System choice retained");
        reset(true,true,true,true,true,false,2);p=new OnboardingAppearanceCompatibilityFixture();p.draft.theme=THEME_DARK;
        var exactDark=Theme.night;check(!p.apply()&&!p.didApplyFail(),"Dark theme alone independent of dock");
        exactWrites("theme-mode","theme-key:custom-dark","auto-night-cancel","theme:custom-dark");check(Theme.active==exactDark&&Theme.selectedAutoNightType==Theme.AUTO_NIGHT_TYPE_NONE,"prefer existing configured dark theme rather than overwrite with default");
        reset(true,true,true,true,true,false,2);p=new OnboardingAppearanceCompatibilityFixture();p.draft.theme=THEME_LIGHT;
        var exactLight=Theme.active;check(!p.apply(),"already matching active day theme only pins auto-night choice");exactWrites("theme-mode","theme-key:custom-light","auto-night-cancel");check(Theme.active==exactLight&&Theme.dayKey.equals("custom-light")&&Theme.checkedWrites==1&&Theme.legacyWrites==0,"already matching theme is durably pinned without rerender");
        reset(true,true,true,true,true,false,2);Theme.night=null;p=new OnboardingAppearanceCompatibilityFixture();p.draft.theme=THEME_DARK;
        check(!p.apply()&&!p.didApplyFail(),"fallback when configured dark is absent");exactWrites("theme-mode","theme-key:Night","auto-night-cancel","theme:Night");
    }
    static void explicitThemeIdentity(){
        // If automatic night already displays exactly the chosen dark theme,
        // explicit Dark still promotes that actual object to manual day mode.
        reset(true,true,true,true,true,false,2);Theme.active=Theme.night;
        var exactNight=Theme.night;var p=new OnboardingAppearanceCompatibilityFixture();p.draft.theme=THEME_DARK;
        check(!p.apply()&&!p.didApplyFail(),"same active auto-night theme can be pinned manually");
        exactWrites("theme-mode","theme-key:custom-dark","auto-night-cancel","theme:custom-dark");
        check(Theme.active==exactNight&&Theme.day==exactNight&&Theme.night==exactNight,"actual night theme object becomes day selection without replacing configured night");
        reset(true,true,true,true,true,false,2);Theme.active=Theme.night;
        var exactDay=Theme.day;exactNight=Theme.night;p=new OnboardingAppearanceCompatibilityFixture();p.draft.theme=THEME_LIGHT;
        check(!p.apply()&&!p.didApplyFail(),"manual light while night is shown chooses saved custom day");
        exactWrites("theme-mode","theme-key:custom-light","auto-night-cancel","theme:custom-light");
        check(Theme.day==exactDay&&Theme.active==exactDay&&Theme.night==exactNight,"same saved day/night object identities preserved");
        reset(true,true,true,true,true,false,2);Theme.active=Theme.day=new Theme.ThemeInfo("other-dark",true);
        Theme.night=new Theme.ThemeInfo("configured-dark",true);p=new OnboardingAppearanceCompatibilityFixture();p.draft.theme=THEME_LIGHT;
        check(!p.apply()&&!p.didApplyFail(),"mismatched configured day uses normal default light fallback");
        exactWrites("theme-mode","theme-key-remove","auto-night-cancel","theme:Blue");
        check(Theme.day==Theme.active&&"Blue".equals(Theme.active.name)&&Theme.dayKey==null,"exact default fallback and absent persisted theme key retained");
        reset(true,true,false,true,true,false,2);p=new OnboardingAppearanceCompatibilityFixture();p.draft.theme=THEME_DARK;p.draft.dock=true;
        check(p.apply()&&!p.didApplyFail(),"ordinary explicit theme and confirmed real dock change permit optional restart");
        exactWrites("dock","theme-mode","theme-key:custom-dark","auto-night-cancel","theme:custom-dark");
        check(Theme.checkedWrites==1&&Theme.legacyWrites==0&&Theme.dayKey.equals("custom-dark")&&Theme.persistedMode==Theme.AUTO_NIGHT_TYPE_NONE,"one checked fixed selection before restart");
        int count=writes.size();check(p.apply()&&!p.didApplyFail()&&writes.size()==count,"repeated explicit theme+actual dock completion never writes or reapplies again");
    }
    static void checkedFontOutcomes(){
        reset(true,false,false,true,true,false,2);var p=new OnboardingAppearanceCompatibilityFixture();p.draft.font=3;p.draft.dock=true;InterfaceFonts.result=InterfaceFonts.ApplyResult.REJECTED;
        check(p.apply()&&p.didFontApplyFail()&&!p.didFontApplyUnconfirmed(),"known font validation rejection preserves independent verified dock restart");exactWrites("dock","font:3:1");
        check(InterfaceFonts.family==2,"known rejected font keeps old selection");int count=writes.size();check(p.apply()&&writes.size()==count,"known rejection remains one-shot outcome");
        reset(true,false,false,true,true,false,2);p=new OnboardingAppearanceCompatibilityFixture();p.draft.font=3;p.draft.dock=true;InterfaceFonts.result=InterfaceFonts.ApplyResult.UNCONFIRMED;
        check(!p.apply()&&p.didFontApplyFail()&&p.didFontApplyUnconfirmed(),"uncertain persisted font must suppress process restart even though dock confirmed");
        exactWrites("dock","font:3:1");count=writes.size();check(!p.apply()&&p.didApplyFail()&&writes.size()==count,"uncertain font outcome cannot trigger automatic repeat");
    }
    static void effectiveRealDock(){
        reset(true,false,false,true,true,false,2);MainTabsLayout.hidden=true;
        var p=new OnboardingAppearanceCompatibilityFixture();p.draft.dock=true;
        check(!p.apply()&&!p.didApplyFail(),"when the actual bottom navigation is hidden, changing raw dock is durable but not a structural restart");exactWrites("dock");
        check(AppearanceConfig.floatingDock.Bool()&&!MainTabsUiHelper.isFloatingDock(),"retain raw dock for later visible navigation");
        reset(true,false,true,true,true,false,2);p=new OnboardingAppearanceCompatibilityFixture();p.draft.style=STYLE_EXPRESSIVE;
        check(!p.apply(),"Material to Expressive while actual effective dock still enabled is not structural");
        exactWrites(BuiltInFeatures.MATERIALLESS_REDESIGNS,BuiltInFeatures.EXPRESSIVE_SETTINGS,"typeface-cache","font-refresh");
    }
    public static void main(String[] args){switch(args[0]){case "classic"->currentAndClassic();case "enabled"->enabledChanges();case "themes"->explicitThemes();case "theme-identity"->explicitThemeIdentity();case "actual-dock"->effectiveRealDock();case "font-outcomes"->checkedFontOutcomes();default->throw new AssertionError(args[0]);}}
}
class Context{static final int MODE_PRIVATE=0;Prefs getSharedPreferences(String name,int mode){return new Prefs();}}
class Prefs{int getInt(String key,int fallback){return InterfaceFonts.family;}boolean getBoolean(String key,boolean fallback){return ChatCardStyle.cards;}}
class MessagesController{static Prefs getGlobalMainSettings(){return new Prefs();}}
class BuiltInFeatures{
    static int profileAvatarShape(){return 2;} static int composerButtonShape(){return 0;}
    static int profileAvatarPosition(){return 1;}
    static boolean commitOnboardingShapes(Integer a,Integer c,Integer p){throw new AssertionError("old draft wrote new settings");}

    static final String MATERIALLESS_REDESIGNS="redesigns",EXPRESSIVE_SETTINGS="expressive",MATERIAL_MOTION="motion",LARGE_CARDS="large";
    static int batches;static final Map<String,Boolean> values=new HashMap<>();static boolean bool(String key,boolean def){return values.getOrDefault(key,def);}static boolean redesignsEnabled(){return bool(MATERIALLESS_REDESIGNS,true);}
    static void setBool(String key,boolean value){values.put(key,value);OnboardingAppearanceCompatibilityFixture.changed(key);}
    static boolean commitAppearanceBooleans(Boolean redesigns,Boolean expressive,Boolean motion,Boolean large){if(redesigns==null&&expressive==null&&motion==null&&large==null)throw new AssertionError("no-op editor");batches++;if(redesigns!=null)setBool(MATERIALLESS_REDESIGNS,redesigns);if(expressive!=null)setBool(EXPRESSIVE_SETTINGS,expressive);if(motion!=null)setBool(MATERIAL_MOTION,motion);if(large!=null)setBool(LARGE_CARDS,large);return true;}
}
class AppearanceConfig{static final Dock floatingDock=new Dock();static boolean floatingDock(){return BuiltInFeatures.redesignsEnabled()&&floatingDock.Bool();}
    static class Dock{boolean value;boolean Bool(){return value;}void setConfigBool(boolean value){this.value=value;OnboardingAppearanceCompatibilityFixture.changed("dock");}boolean setConfigBoolChecked(boolean value){setConfigBool(value);return true;}}}
class ChatCardStyle{static boolean cards;static void setEnabled(boolean enabled){cards=enabled;OnboardingAppearanceCompatibilityFixture.changed("cards");}static boolean setEnabledChecked(boolean enabled){setEnabled(enabled);return true;}}
class MainTabsLayout{static boolean hidden;static boolean isBottomNavigationHidden(){return hidden;}}
class MainTabsUiHelper{ // PRODUCTION_DOCK
}
class AndroidUtilities{static void clearTypefaceCache(){OnboardingAppearanceCompatibilityFixture.changed("typeface-cache");}}
class InterfaceFonts{static final int DEFAULT=0,LAST_FAMILY=7;static int family,weight;static int selected(){return family;}static int weight(int family){return weight;}enum ApplyResult{APPLIED,REJECTED,UNCONFIRMED}static ApplyResult result=ApplyResult.APPLIED;static ApplyResult applyChecked(int selected,int weight,Object preview){if(result!=ApplyResult.REJECTED){family=selected;InterfaceFonts.weight=weight;}OnboardingAppearanceCompatibilityFixture.changed("font:"+selected+":"+weight);return result;}}
class Theme{
    static final int AUTO_NIGHT_TYPE_SYSTEM=3,AUTO_NIGHT_TYPE_NONE=0;static int selectedAutoNightType,persistedMode,checkedWrites,legacyWrites;static String dayKey;static ThemeInfo active,day,night;
    static final class ThemeInfo{String name;boolean dark;ThemeInfo(String name,boolean dark){this.name=name;this.dark=dark;}boolean isDark(){return dark;}}
    static ThemeInfo getActiveTheme(){return active;}static ThemeInfo getCurrentNightTheme(){return night;}static ThemeInfo getCurrentTheme(){return day;}static ThemeInfo getTheme(String name){return new ThemeInfo(name,"Night".equals(name));}static boolean isCurrentThemeNight(){return active==night;}
    static boolean setAutoNightThemeModeChecked(int mode){selectedAutoNightType=persistedMode=mode;checkedWrites++;OnboardingAppearanceCompatibilityFixture.changed("theme-mode");return true;}
    static boolean isOnboardingThemeModeCurrent(int mode){return mode==selectedAutoNightType&&mode==persistedMode;}
    static boolean canApplyOnboardingTheme(){return true;}
    static boolean applyThemeCheckedForOnboarding(ThemeInfo theme){if(theme==null)return false;selectedAutoNightType=persistedMode=AUTO_NIGHT_TYPE_NONE;dayKey="Blue".equals(theme.name)?null:theme.name;checkedWrites++;OnboardingAppearanceCompatibilityFixture.changed("theme-mode");OnboardingAppearanceCompatibilityFixture.changed(dayKey==null?"theme-key-remove":"theme-key:"+dayKey);cancelAutoNightThemeCallbacks();if(theme!=active||theme!=day||isCurrentThemeNight()){active=day=theme;OnboardingAppearanceCompatibilityFixture.changed("theme:"+theme.name);}return true;}
    static void saveAutoNightThemeConfig(){legacyWrites++;OnboardingAppearanceCompatibilityFixture.changed("night-config");}static void checkAutoNightThemeConditions(boolean force){OnboardingAppearanceCompatibilityFixture.changed("auto-night-check");}static void cancelAutoNightThemeCallbacks(){OnboardingAppearanceCompatibilityFixture.changed("auto-night-cancel");}
    static void applyTheme(ThemeInfo theme,boolean save,boolean night){legacyWrites++;if(!save||night)throw new AssertionError("old explicit manual theme behavior");active=day=theme;OnboardingAppearanceCompatibilityFixture.changed("theme:"+theme.name);}
    static void refreshInterfaceFonts(){OnboardingAppearanceCompatibilityFixture.changed("font-refresh");}
}
class org{static class telegram{static class messenger{static class FileLog{static void e(Throwable e){throw new AssertionError(e);}}}}}

class OnboardingMotionPanel { static boolean save(OnboardingPreferenceDraft.MotionChoices choices) { throw new AssertionError("old draft wrote animation choices"); } }

class OnboardingPlayerPanel { static boolean save(int selected) { throw new AssertionError("old draft wrote player style"); } }
class OnboardingMessageActionsPanel { static boolean save(String initial,String selected) { throw new AssertionError("old draft wrote menu options"); } }
