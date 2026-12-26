package app.exteraless.backup;

import app.exteraless.appearance.AppearanceConfig;
import app.exteraless.drawer.MainMenuItem;
import app.exteraless.drawer.MainMenuLayout;
import app.exteraless.icons.IconPacksConfig;
import com.exteragram.messenger.ExteraConfig;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import tw.nekomimi.nekogram.config.ConfigItem;
import xyz.nextalone.nagram.NaConfig;

/** Actual ETG parser/table and extracted actual legacy facade, same real drawer persistence. */
public class EtgFacadeMenuFixture {
    static final int DIV=MainMenuItem.DIVIDER.getId();
    static final int ARCH=MainMenuItem.ARCHIVE.getId(), GROUP=MainMenuItem.NEW_GROUP.getId(), PROFILE=MainMenuItem.PROFILE.getId();
    static final int CHANNEL=MainMenuItem.NEW_CHANNEL.getId(), SAVED=MainMenuItem.SAVED.getId(), WALLET=MainMenuItem.WALLET.getId();
    static final int CONTACTS=MainMenuItem.CONTACTS.getId(), SETTINGS=MainMenuItem.SETTINGS.getId(), PLUGINS=MainMenuItem.PLUGINS.getId();
    static final int QR=MainMenuItem.QR.getId();
    static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
    static void equal(Object actual,Object expected,String label){if(!Objects.equals(actual,expected))throw new AssertionError(label+": expected "+expected+", got "+actual);}
    static List<Integer> ids(Integer... values){return Arrays.asList(values);}
    static List<String> packs(String... values){return Arrays.asList(values);}
    static String jsonIds(List<Integer> ids){return ids.toString();}
    static void seed(){
        NaConfig.INSTANCE.getHideBottomNavigationBar().setConfigBool(false);
        MainMenuLayout.save(ids(ARCH,DIV,GROUP,DIV,WALLET,SETTINGS),ids(CHANNEL,CONTACTS,PLUGINS,QR));
        IconPacksConfig.setActivePackIds(packs("alpha","beta"));
        IconPacksConfig.resetCounters();ConfigItem.resetWrites();
    }
    static JsonObject backup(List<Integer> visible,List<Integer> hidden,Integer navMode){
        JsonObject document=new JsonObject(),section=new JsonObject();document.add("exteraconfig",section);
        if(visible!=null)section.addProperty("mainMenuLayout",jsonIds(visible));
        if(hidden!=null)section.addProperty("mainMenuHiddenItems",jsonIds(hidden));
        if(navMode!=null)section.addProperty("bottomNavigationBarMode",navMode);
        return document;
    }
    static JsonObject importEtg(File dir,String name,JsonObject backup,boolean prepared,int count) throws Exception {
        File fixture=new File(dir,name+".extera");
        Files.write(fixture.toPath(),InvisibleEncryptor.encode(backup.toString()).getBytes(StandardCharsets.UTF_8));
        require(EtgBackup.isBackup(fixture),name+" actual legacy file recognition");
        JsonObject parsed=EtgBackup.readBackupForImport(fixture);
        equal(parsed,backup,name+" historical ETG wrapped parser tree");
        equal(EtgBackup.countKnownKeys(parsed),count,name+" actual known key count");
        if(prepared){
            EtgBackup.ImportValidation validation=EtgBackup.captureImportValidation();
            FutureTask<EtgBackup.PreparedImport> task=new FutureTask<>(()->validation.prepare(parsed));
            Thread worker=new Thread(task,"synthetic-etg-facade-preview");worker.start();
            EtgBackup.PreparedImport plan=task.get(5,TimeUnit.SECONDS);
            equal(plan.countKnownKeys(),count,name+" actual prepared key count");
            equal(EtgBackup.applyPreparedImport(plan),count,name+" actual prepared application");
        }else equal(EtgBackup.applyBackup(parsed),count,name+" actual raw application");
        return parsed;
    }
    static JsonObject ordinaryEtg(){return backup(ids(CHANNEL,DIV,PROFILE,DIV,SAVED),ids(ARCH,WALLET,CHANNEL,QR),null);}
    static void assertNativeEtg(String label){
        equal(MainMenuLayout.getLayout(),ids(CHANNEL,DIV,PROFILE,DIV,SAVED),label+" ETG visible exact order and repeated divider");
        equal(MainMenuLayout.getHiddenItems().subList(0,3),ids(ARCH,WALLET,QR),label+" ETG hidden ordered prefix and conflict repair");
        require(Collections.disjoint(MainMenuLayout.getLayout(),MainMenuLayout.getHiddenItems()),label+" complete native partition disjoint");
    }
    static void assertSynced(ArrayList<Integer> visible,ArrayList<Integer> hidden,String label){
        require(ExteraConfig.getMainMenuLayout()==visible,label+" visible ArrayList identity remains public/stable");
        require(ExteraConfig.getMainMenuHiddenItems()==hidden,label+" hidden ArrayList identity remains public/stable");
        equal(visible,MainMenuLayout.getLayout(),label+" retained visible list reflects actual canonical native order");
        equal(hidden,MainMenuLayout.getHiddenItems(),label+" retained hidden list reflects actual canonical native order");
    }
    static void exportedMatchesNative(String label){
        int prior=ConfigItem.totalWrites();
        JsonObject section=JsonParser.parseString(EtgBackup.buildBackup(false)).getAsJsonObject().getAsJsonObject("exteraconfig");
        JsonElement v=section.get("mainMenuLayout"),h=section.get("mainMenuHiddenItems");
        require(v.isJsonPrimitive()&&v.getAsJsonPrimitive().isString(),label+" historical visible array string preserved");
        require(h.isJsonPrimitive()&&h.getAsJsonPrimitive().isString(),label+" historical hidden array string preserved");
        equal(JsonParser.parseString(v.getAsString()),JsonParser.parseString(jsonIds(MainMenuLayout.getLayout())),label+" actual ETG visible export order follows native menu");
        equal(JsonParser.parseString(h.getAsString()),JsonParser.parseString(jsonIds(MainMenuLayout.getHiddenItems())),label+" actual ETG hidden export order follows native menu");
        equal(ConfigItem.totalWrites(),prior,label+" actual export never writes menu or unrelated prefs");
    }
    static void signatures(){
        for(String name:new String[]{"getDefaultMainMenuLayout","getMainMenuLayout","getMainMenuHiddenItems","getIconPacksLayout","getIconPacksHidden"}){
            try{Method method=ExteraConfig.class.getMethod(name);require(Modifier.isStatic(method.getModifiers())&&Modifier.isPublic(method.getModifiers()),name+" public static signature");equal(method.getReturnType(),ArrayList.class,name+" retains Java/Chaquopy ArrayList return contract");}
            catch(ReflectiveOperationException e){throw new AssertionError(e);}
        }
        for(String name:new String[]{"saveMainMenuLayout","sanitizeMenu","ensureSettingsVisibility","saveIconPacksLayout","loadConfig","reloadConfig","init"}){
            try{Method method=ExteraConfig.class.getMethod(name);require(Modifier.isStatic(method.getModifiers())&&Modifier.isPublic(method.getModifiers()),name+" public static signature");equal(method.getReturnType(),void.class,name+" retains legacy void signature");}
            catch(ReflectiveOperationException e){throw new AssertionError(e);}
        }
        List<Integer> copy=ExteraConfig.getDefaultMainMenuLayout();copy.clear();require(!ExteraConfig.getDefaultMainMenuLayout().isEmpty(),"default layout getter remains a separately mutable copy");
    }
    static void cleanRead(File dir)throws Exception{
        seed();ArrayList<Integer> visible=ExteraConfig.getMainMenuLayout(),hidden=ExteraConfig.getMainMenuHiddenItems();
        assertSynced(visible,hidden,"initial clean facade");
        importEtg(dir,"clean-raw",ordinaryEtg(),false,2);assertNativeEtg("raw import");
        ConfigItem.resetWrites();
        require(ExteraConfig.getMainMenuLayout()==visible,"first access after ETG keeps held visible object");
        equal(hidden,MainMenuLayout.getHiddenItems(),"refresh both in-place even if only visible getter called");
        assertSynced(visible,hidden,"clean facade observes raw ETG import");
        ExteraConfig.sanitizeMenu();assertSynced(visible,hidden,"sanitize preserves actual imported repeated dividers");
        equal(ConfigItem.totalWrites(),0,"clean read/sanitize never rewrites ETG menu");
        exportedMatchesNative("clean raw import");
    }
    static void cleanSave(File dir)throws Exception{
        seed();ArrayList<Integer> visible=ExteraConfig.getMainMenuLayout(),hidden=ExteraConfig.getMainMenuHiddenItems();
        importEtg(dir,"clean-prepared",ordinaryEtg(),true,2);assertNativeEtg("prepared import");
        String imported=AppearanceConfig.mainMenuLayout.String();ConfigItem.resetWrites();
        // Deliberately do not call either accessor between the native write
        // and plugin save. A clean retained list cannot overwrite newer ETG.
        ExteraConfig.saveMainMenuLayout();
        equal(AppearanceConfig.mainMenuLayout.String(),imported,"stale clean facade save must not restore pre-ETG menu");
        equal(ConfigItem.totalWrites(),0,"stale clean save is not a storage write");
        assertSynced(visible,hidden,"clean facade save refreshes both held list instances");
        exportedMatchesNative("clean prepared import");
    }
    static void dirtyDraft(File dir)throws Exception{
        seed();ArrayList<Integer> visible=ExteraConfig.getMainMenuLayout(),hidden=ExteraConfig.getMainMenuHiddenItems();
        List<Integer> draftVisible=ids(PROFILE,DIV,PROFILE,DIV,ARCH,WALLET,999999,SETTINGS);
        List<Integer> draftHidden=ids(ARCH,GROUP,DIV,WALLET,CHANNEL,CHANNEL);
        visible.clear();visible.addAll(draftVisible);hidden.clear();hidden.addAll(draftHidden);
        importEtg(dir,"dirty-conflict",ordinaryEtg(),true,2);assertNativeEtg("native import while dirty draft exists");
        String imported=AppearanceConfig.mainMenuLayout.String();ConfigItem.resetWrites();
        require(ExteraConfig.getMainMenuLayout()==visible&&ExteraConfig.getMainMenuHiddenItems()==hidden,"unsaved retained objects remain usable");
        equal(visible,draftVisible,"unsaved plugin visible draft survives ETG refresh request");
        equal(hidden,draftHidden,"unsaved plugin hidden draft survives ETG refresh request");
        equal(AppearanceConfig.mainMenuLayout.String(),imported,"getter cannot apply unsaved draft");
        equal(ConfigItem.totalWrites(),0,"reading dirty facade must not persist it");
        ExteraConfig.saveMainMenuLayout();
        equal(MainMenuLayout.getLayout(),ids(PROFILE,DIV,DIV,ARCH,WALLET,SETTINGS),"explicit dirty save uses draft and retains repeated divider occurrences");
        equal(MainMenuLayout.getHiddenItems().subList(0,2),ids(GROUP,CHANNEL),"explicit dirty save canonicalizes hidden duplicates/conflicts");
        equal(ConfigItem.totalWrites(),1,"explicit dirty save writes exactly one native menu key");
        assertSynced(visible,hidden,"explicit dirty save refreshes normalized retained lists");
        ExteraConfig.saveMainMenuLayout();equal(ConfigItem.totalWrites(),1,"second now-clean facade save is no-op");
        exportedMatchesNative("dirty explicit save exports canonical draft");
    }
    @SuppressWarnings({"rawtypes","unchecked"})
    static void normalizedNoop(File dir)throws Exception{
        seed();ArrayList<Integer> visible=ExteraConfig.getMainMenuLayout(),hidden=ExteraConfig.getMainMenuHiddenItems();
        // A plugin can mutate the legacy raw ArrayList with invalid/duplicate
        // values; these do not constitute an effective edit after normalization.
        visible.add(ARCH);visible.add(999999);visible.add(null);
        hidden.add(DIV);hidden.add(ARCH);hidden.add(hidden.get(0));
        ((ArrayList)visible).add("foreign-boxed-value");((ArrayList)hidden).add(Long.valueOf(ARCH));
        importEtg(dir,"invalid-only",ordinaryEtg(),false,2);String imported=AppearanceConfig.mainMenuLayout.String();
        ConfigItem.resetWrites();ExteraConfig.saveMainMenuLayout();
        equal(AppearanceConfig.mainMenuLayout.String(),imported,"invalid-only normalized-equivalent dirty cache cannot overwrite newer ETG data");
        equal(ConfigItem.totalWrites(),0,"invalid-only explicit save performs no redundant write");
        assertSynced(visible,hidden,"invalid-only draft refreshes to newer authoritative ETG pair");

        // A real dirty draft may be exactly what another native writer has
        // already committed. Explicit save then only updates baseline/refs.
        List<Integer> wantedVisible=ids(ARCH,DIV,WALLET,SETTINGS);
        List<Integer> wantedHidden=ids(CHANNEL,PROFILE,QR);
        visible.clear();visible.addAll(wantedVisible);hidden.clear();hidden.addAll(wantedHidden);
        importEtg(dir,"native-equals-draft",backup(wantedVisible,wantedHidden,null),true,2);
        imported=AppearanceConfig.mainMenuLayout.String();ConfigItem.resetWrites();ExteraConfig.saveMainMenuLayout();
        equal(AppearanceConfig.mainMenuLayout.String(),imported,"native-equal effective dirty explicit save preserves canonical storage");
        equal(ConfigItem.totalWrites(),0,"native-equal draft must not redundantly write");
        assertSynced(visible,hidden,"native-equal draft canonical retained lists refresh");
        exportedMatchesNative("native-equal draft");
    }
    static void validDirtySanitize(File dir)throws Exception{
        seed();ArrayList<Integer> visible=ExteraConfig.getMainMenuLayout(),hidden=ExteraConfig.getMainMenuHiddenItems();
        // Reorder only, no invalid values or partition changes: legacy
        // sanitize() must leave this already-valid draft unsaved.
        List<Integer> wantedVisible=ids(WALLET,DIV,GROUP,DIV,ARCH,SETTINGS);
        List<Integer> wantedHidden=new ArrayList<>(hidden);
        visible.clear();visible.addAll(wantedVisible);
        importEtg(dir,"valid-draft",ordinaryEtg(),false,2);String imported=AppearanceConfig.mainMenuLayout.String();
        ConfigItem.resetWrites();ExteraConfig.sanitizeMenu();
        equal(AppearanceConfig.mainMenuLayout.String(),imported,"valid dirty sanitize does not apply unsaved reorder over new ETG state");
        equal(ConfigItem.totalWrites(),0,"already valid dirty draft sanitize is no-write");
        equal(visible,wantedVisible,"valid unsaved reorder and divider tokens survive sanitize");
        equal(hidden,wantedHidden,"valid unsaved opposite partition survives sanitize");
        ExteraConfig.saveMainMenuLayout();equal(ConfigItem.totalWrites(),1,"explicit save still applies valid dirty draft once");
        equal(MainMenuLayout.getLayout(),wantedVisible,"explicit save restores requested reorder");
        assertSynced(visible,hidden,"valid dirty explicit save");
        exportedMatchesNative("valid dirty sanitize then explicit save");
    }
    static void defaultsAndNav(File dir)throws Exception{
        seed();ArrayList<Integer> visible=ExteraConfig.getMainMenuLayout(),hidden=ExteraConfig.getMainMenuHiddenItems();
        MainMenuLayout.reset();String raw=AppearanceConfig.mainMenuLayout.String();equal(raw,"","native reset default sentinel");
        ConfigItem.resetWrites();ExteraConfig.saveMainMenuLayout();equal(AppearanceConfig.mainMenuLayout.String(),"","clean stale facade save preserves native reset sentinel");
        ExteraConfig.sanitizeMenu();assertSynced(visible,hidden,"clean default facade");require(!MainMenuLayout.isCustomized(),"clean facade cannot customize default layout");
        equal(ConfigItem.totalWrites(),0,"default clean save/sanitize no writes");
        importEtg(dir,"nav-only",backup(null,null,1),true,1);
        equal(AppearanceConfig.mainMenuLayout.String(),"","nav-only ETG change must not write menu sentinel");ConfigItem.resetWrites();
        assertSynced(visible,hidden,"clean facade observes new mandatory Settings under hidden nav");
        require(visible.contains(SETTINGS)&&!hidden.contains(SETTINGS),"Settings reachable exactly once with hidden bottom tabs");
        ExteraConfig.saveMainMenuLayout();equal(AppearanceConfig.mainMenuLayout.String(),"","clean facade preserves default sentinel after dynamic nav change");
        equal(ConfigItem.totalWrites(),0,"clean nav refresh no writes");
    }
    static void ensureSettings(File dir)throws Exception{
        seed();ArrayList<Integer> visible=ExteraConfig.getMainMenuLayout(),hidden=ExteraConfig.getMainMenuHiddenItems();
        importEtg(dir,"ensure-settings",ordinaryEtg(),true,2);assertNativeEtg("prepared import before explicit legacy Settings promotion");
        require(!MainMenuLayout.getLayout().contains(SETTINGS)&&MainMenuLayout.getHiddenItems().contains(SETTINGS),"Settings hideable with bottom tabs shown");
        ConfigItem.resetWrites();ExteraConfig.ensureSettingsVisibility();
        equal(MainMenuLayout.getLayout(),ids(CHANNEL,DIV,PROFILE,DIV,SAVED,SETTINGS),"explicit legacy ensure Settings promotes it within latest ETG layout, not stale cache");
        require(!MainMenuLayout.getHiddenItems().contains(SETTINGS),"promoted Settings appears exactly once");
        equal(ConfigItem.totalWrites(),1,"explicit promotion saves one menu key");
        assertSynced(visible,hidden,"Settings promotion in-place facade refresh");
        ExteraConfig.ensureSettingsVisibility();equal(ConfigItem.totalWrites(),1,"already visible Settings legacy ensure is no-op");
        exportedMatchesNative("Settings promotion exports latest ETG order");
    }
    static void iconsAndReload(File dir)throws Exception{
        seed();ArrayList<Integer> visible=ExteraConfig.getMainMenuLayout(),hidden=ExteraConfig.getMainMenuHiddenItems();
        ArrayList<String> active=ExteraConfig.getIconPacksLayout(),hiddenPacks=ExteraConfig.getIconPacksHidden();
        equal(active,packs("alpha","beta"),"initial icon cache follows native active order");
        active.add("draft");hiddenPacks.add("hidden-draft");int iconReads=IconPacksConfig.reads;
        importEtg(dir,"icon-isolation",ordinaryEtg(),false,2);ConfigItem.resetWrites();
        assertSynced(visible,hidden,"actual ETG refresh while icon draft exists");
        require(ExteraConfig.getIconPacksLayout()==active&&ExteraConfig.getIconPacksHidden()==hiddenPacks,"icon ArrayList identities preserved");
        equal(active,packs("alpha","beta","draft"),"menu refresh cannot reload active icon draft");
        equal(hiddenPacks,packs("hidden-draft"),"menu refresh cannot reset hidden icon draft");
        equal(IconPacksConfig.reads,iconReads,"menu refresh keeps icon cache lifecycle independent");
        equal(IconPacksConfig.writes,0,"menu refresh must not persist icon drafts");
        ExteraConfig.saveIconPacksLayout();equal(IconPacksConfig.nativeActive(),active,"legacy explicit icon save uses current draft order");
        equal(IconPacksConfig.writes,1,"one explicit icon save");
        visible.clear();visible.add(PROFILE);active.add("unsaved");
        IconPacksConfig.setActivePackIds(packs("external","new"));
        MainMenuLayout.save(ids(WALLET,DIV,SAVED),ids(SETTINGS,PROFILE));
        ConfigItem.resetWrites();ExteraConfig.reloadConfig();
        assertSynced(visible,hidden,"explicit reload discards unsaved menu draft and uses native latest");
        require(ExteraConfig.getIconPacksLayout()==active&&ExteraConfig.getIconPacksHidden()==hiddenPacks,"explicit reload keeps the public icon list object identities");
        equal(active,packs("external","new"),"explicit reload preserves historical active icon refresh semantics");
        equal(hiddenPacks,packs("hidden-draft"),"explicit reload preserves historical in-memory hidden icon list");
        equal(ConfigItem.totalWrites(),0,"explicit reload is a read, not a menu save");
        exportedMatchesNative("after explicit reload");
    }
    public static void main(String[] args)throws Exception{
        ConfigItem.markOwner();File dir=new File(args[1]);
        switch(args[0]){case "signatures":signatures();break;case "clean-read":cleanRead(dir);break;case "clean-save":cleanSave(dir);break;case "dirty-draft":dirtyDraft(dir);break;case "normalized-noop":normalizedNoop(dir);break;case "valid-dirty-sanitize":validDirtySanitize(dir);break;case "defaults-nav":defaultsAndNav(dir);break;case "ensure-settings":ensureSettings(dir);break;case "icons-reload":iconsAndReload(dir);break;default:throw new AssertionError(args[0]);}
    }
}
