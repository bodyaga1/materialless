import java.util.*;

/** Actual ExteraConfig public menu/icon layout methods, actual native layout and registry.
 * Only synthetic storage and icon pack coordination are substituted. No plugins execute. */
public class MainMenuFacadeFixture {
    static final int DIV=MainMenuItem.DIVIDER.getId(), ARCH=MainMenuItem.ARCHIVE.getId(), SAVED=MainMenuItem.SAVED.getId(), SETTINGS=MainMenuItem.SETTINGS.getId(),
        CONTACTS=MainMenuItem.CONTACTS.getId(), PROFILE=MainMenuItem.PROFILE.getId(), CHANNEL=MainMenuItem.NEW_CHANNEL.getId(), BOTS=MainMenuItem.BOTS.getId(), WALLET=MainMenuItem.WALLET.getId();
    static final ConfigItem STORE=AppearanceConfig.mainMenuLayout;
    static List<Integer> ids(Integer... values){return Arrays.asList(values);}
    static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
    static void equal(Object actual,Object expected,String label){if(!Objects.equals(actual,expected))throw new AssertionError(label+": actual="+actual+" expected="+expected);}
    static void initial(List<Integer> v,List<Integer> h,boolean navHidden){MainTabsLayout.hidden=navHidden;STORE.value="";STORE.writes=0;MainMenuLayout.save(v,h);STORE.writes=0;}
    static void rawDefault(boolean navHidden){MainTabsLayout.hidden=navHidden;STORE.value="";STORE.writes=0;}
    static void noWrites(String raw,String label){equal(STORE.value,raw,label+": exact native storage preserved");equal(STORE.writes,0,label+": no config write");}
    static record Cache(ArrayList<Integer> visible,ArrayList<Integer> hidden){}
    static Cache cache(){return new Cache(ExteraConfig.getMainMenuLayout(),ExteraConfig.getMainMenuHiddenItems());}
    static void identity(Cache c,String label){require(ExteraConfig.getMainMenuLayout()==c.visible&&ExteraConfig.getMainMenuHiddenItems()==c.hidden,label+": original public mutable ArrayList identities retained");}
    static void canonical(Cache c,String label){
        equal(c.visible,MainMenuLayout.getLayout(),label+": held visible list equals native canonical layout");equal(c.hidden,MainMenuLayout.getHiddenItems(),label+": held hidden equals native canonical layout");identity(c,label);
        Set<Integer> known=new HashSet<>(MainMenuLayout.getAllItemIds()),seen=new HashSet<>();
        for(Integer id:c.visible){if(id!=null&&id==DIV)continue;require(known.contains(id)&&seen.add(id),label+": visible ordinary known/unique");}
        for(Integer id:c.hidden)require(known.contains(id)&&seen.add(id),label+": hidden known/unique and disjoint");equal(seen,known,label+": complete partition");
    }
    static void nativeEdit(String kind){
        switch(kind){
            case "editor":MainMenuLayout.save(ids(SAVED,ARCH,WALLET,SETTINGS),ids(CHANNEL,CONTACTS));break;
            case "import":MainMenuLayout.saveImported(ids(CHANNEL,DIV,DIV,SAVED),ids(ARCH,SETTINGS));break;
            case "hidden":MainMenuLayout.saveImported(null,ids(ARCH,SAVED,CONTACTS));break;
            case "reset":MainMenuLayout.reset();break;
            case "bottom":MainTabsLayout.hidden=true;break;
            default:throw new AssertionError(kind);
        }
        STORE.writes=0;
    }
    static void cleanDefault(){
        rawDefault(false);Cache c=cache();String raw=STORE.value;canonical(c,"initial default");
        ExteraConfig.saveMainMenuLayout();noWrites(raw,"clean explicit save of unmodified default view");require(!MainMenuLayout.isCustomized(),"legacy default sentinel remains unset");
        ExteraConfig.sanitizeMenu();ExteraConfig.loadConfig();noWrites(raw,"clean sanitize/load no materialization");canonical(c,"after clean default operations");
    }
    static void sanitizeCleanDividers(){
        initial(ids(ARCH,DIV,DIV,SAVED,SETTINGS),ids(PROFILE,CONTACTS),false);Cache c=cache();String old=STORE.value;
        ExteraConfig.sanitizeMenu();noWrites(old,"clean native partition already valid despite repeated dividers");canonical(c,"clean divider sanitize");equal(Collections.frequency(c.visible,DIV),2,"sanitize preserves both visible separators");
    }
    static void cleanRawRepair(){
        MainTabsLayout.hidden=false;STORE.value="14,14,-1,-1,999999;14,8,-1,3,3";STORE.writes=0;String old=STORE.value;
        Cache c=cache();canonical(c,"initial façade normalizes read-only legacy raw");ExteraConfig.sanitizeMenu();ExteraConfig.saveMainMenuLayout();
        noWrites(old,"clean normalized-equivalent legacy raw not rewritten");canonical(c,"legacy raw retained");equal(Collections.frequency(c.visible,DIV),2,"legacy repeated divider remains visible");
    }
    static void cleanExternal(String kind,boolean firstGetter){
        initial(ids(ARCH,SAVED),ids(PROFILE,SETTINGS,CONTACTS),false);Cache c=cache();nativeEdit(kind);String external=STORE.value;
        if(firstGetter){identity(c,"clean getter triggers in-place refresh");canonical(c,"clean getter refreshed both original ArrayLists from native "+kind);}
        ExteraConfig.saveMainMenuLayout();noWrites(external,"clean façade save cannot overwrite native "+kind);canonical(c,"held refs updated after native "+kind);
        ExteraConfig.sanitizeMenu();noWrites(external,"clean sanitize after native "+kind);
    }
    static void dirtySave(boolean navHidden){
        initial(ids(ARCH,SAVED),ids(PROFILE,SETTINGS,CONTACTS),navHidden);Cache c=cache();
        c.visible.clear();c.visible.addAll(ids(SAVED,ARCH,DIV,DIV,SAVED,999999,null));
        c.hidden.clear();c.hidden.addAll(ids(ARCH,CHANNEL,CHANNEL,DIV,null,999999,SETTINGS));
        ExteraConfig.saveMainMenuLayout();equal(STORE.writes,1,"actual dirty plugin save persists once");canonical(c,"dirty plugin save post-normalization in place");
        List<Integer> expected=navHidden?ids(SAVED,ARCH,DIV,DIV,SETTINGS):ids(SAVED,ARCH,DIV,DIV);equal(c.visible,expected,"visible known order, repeat dividers, forced Settings only when bottom hidden");
        require(c.hidden.get(0)==CHANNEL&&!c.hidden.contains(ARCH)&&!c.hidden.contains(DIV),"hidden priority and duplicates canonicalized");
        String raw=STORE.value;STORE.writes=0;ExteraConfig.saveMainMenuLayout();noWrites(raw,"canonical post-save view clean, repeat save no-op");
    }
    static void dirtySanitize(boolean navHidden){
        initial(ids(ARCH,SAVED),ids(PROFILE,SETTINGS,CONTACTS),navHidden);Cache c=cache();
        c.visible.clear();c.visible.addAll(ids(SAVED,ARCH,DIV,DIV,SAVED,999999,null));
        c.hidden.clear();c.hidden.addAll(ids(ARCH,CHANNEL,CHANNEL,DIV,null,999999,SETTINGS));
        ExteraConfig.sanitizeMenu();equal(STORE.writes,1,"dirty invalid plugin lists sanitized and persisted at most once");canonical(c,"sanitize canonical in same mutable references");
        equal(Collections.frequency(c.visible,DIV),2,"sanitize never drops repeated visible separators");
        require(!c.hidden.contains(ARCH)&&!c.hidden.contains(DIV),"sanitize resolves cross-section overlap and hidden divider");
        String raw=STORE.value;STORE.writes=0;ExteraConfig.sanitizeMenu();noWrites(raw,"repeat clean sanitize no-op");
    }
    static void dirtyConflict(){
        initial(ids(ARCH,SAVED),ids(PROFILE,CONTACTS),false);Cache c=cache();c.visible.clear();c.visible.addAll(ids(SAVED,DIV,DIV,ARCH));c.hidden.clear();c.hidden.addAll(ids(CHANNEL,SETTINGS));
        List<Integer> pendingV=new ArrayList<>(c.visible),pendingH=new ArrayList<>(c.hidden);nativeEdit("editor");String external=STORE.value;
        identity(c,"dirty plugin lists survive native edit during pending explicit mutation");equal(c.visible,pendingV,"dirty visible plugin edit retained through getter");equal(c.hidden,pendingH,"dirty hidden plugin edit retained through getter");noWrites(external,"dirty reads do not commit implicitly");
        ExteraConfig.saveMainMenuLayout();equal(STORE.writes,1,"explicit dirty plugin save commits intentional changes");canonical(c,"dirty conflict resolved by explicit save");equal(c.visible,pendingV,"pending visible order persisted");require(c.hidden.get(0)==CHANNEL,"pending hidden order persisted");
    }
    static void dirtyThenRevert(){
        initial(ids(ARCH,SAVED),ids(PROFILE,CONTACTS),false);Cache c=cache();List<Integer> baseline=new ArrayList<>(c.visible);
        c.visible.add(DIV);nativeEdit("import");c.visible.clear();c.visible.addAll(baseline);
        String external=STORE.value;ExteraConfig.saveMainMenuLayout();noWrites(external,"plugin reverted pending edit, now clean must yield to native storage");canonical(c,"reverted cache updated in place");
    }
    static void ensureSettings(){
        initial(ids(ARCH,SAVED),ids(SETTINGS,PROFILE),false);Cache c=cache();require(!c.visible.contains(SETTINGS),"Settings may be hidden in native layout with bottom shown");
        ExteraConfig.ensureSettingsVisibility();equal(STORE.writes,1,"explicit facade visibility operation persists intentional change");canonical(c,"explicit Settings visibility");require(c.visible.contains(SETTINGS)&&!c.hidden.contains(SETTINGS),"explicit ensure remains force-visible even with bottom shown");
        STORE.writes=0;String raw=STORE.value;ExteraConfig.ensureSettingsVisibility();noWrites(raw,"already-visible Settings ensure no-op");
    }
    static void ensureExistingNative(){
        initial(ids(ARCH,SAVED),ids(SETTINGS,PROFILE),false);Cache c=cache();MainMenuLayout.save(ids(SAVED,SETTINGS,ARCH),ids(PROFILE,CONTACTS));STORE.writes=0;String raw=STORE.value;
        ExteraConfig.ensureSettingsVisibility();noWrites(raw,"already-visible Settings in newer native layout not overwritten by stale façade");canonical(c,"ensure visible newer native");
    }
    static void reloadIdentity(){
        initial(ids(ARCH,SAVED),ids(PROFILE,CONTACTS),false);IconPacksConfig.active=new ArrayList<>(List.of("icon-A","icon-B"));Cache c=cache();ArrayList<String> icons=ExteraConfig.getIconPacksLayout(),hiddenIcons=ExteraConfig.getIconPacksHidden();
        c.visible.add(DIV);c.hidden.add(999999);icons.add("pending-icon");hiddenIcons.add("hidden-icon");nativeEdit("import");IconPacksConfig.active=new ArrayList<>(List.of("icon-C"));String raw=STORE.value;
        ExteraConfig.reloadConfig();noWrites(raw,"explicit reload never persists dirty pending menu values");canonical(c,"reload discards pending dirty menu values in-place");
        require(ExteraConfig.getIconPacksLayout()==icons&&ExteraConfig.getIconPacksHidden()==hiddenIcons,"public icon ArrayList identities retained across explicit reload");equal(icons,List.of("icon-C"),"explicit reload refreshes active icon packs");equal(hiddenIcons,List.of("hidden-icon"),"legacy hidden icon list state retained by reload");
    }
    static void iconSeparation(){
        initial(ids(ARCH,SAVED),ids(PROFILE,CONTACTS),false);IconPacksConfig.active=new ArrayList<>(List.of("icon-A"));Cache c=cache();ArrayList<String> icons=ExteraConfig.getIconPacksLayout(),hidden=ExteraConfig.getIconPacksHidden();icons.add("pending-icon");hidden.add("hidden-icon");int iconGets=IconPacksConfig.gets;
        nativeEdit("editor");String raw=STORE.value;identity(c,"native menu change triggers refresh");canonical(c,"native menu change refresh while icon edits pending");equal(icons,List.of("icon-A","pending-icon"),"menu refresh does not discard unsaved icon edits");equal(hidden,List.of("hidden-icon"),"menu refresh does not clear hidden icon list");equal(IconPacksConfig.gets,iconGets,"refreshing native menu never reloads icon pack list");
        ExteraConfig.saveIconPacksLayout();equal(IconPacksConfig.active,List.of("icon-A","pending-icon"),"explicit icon save preserves pending list");noWrites(raw,"icon save never writes drawer layout");identity(c,"menu identity after icon save");
    }
    static void iconFirst(){
        initial(ids(ARCH,SAVED),ids(PROFILE,CONTACTS),false);ArrayList<String> icons=ExteraConfig.getIconPacksLayout();icons.add("pending-icon");nativeEdit("import");String raw=STORE.value;
        Cache c=cache();canonical(c,"icon getter does not freeze stale menu cache");ExteraConfig.saveMainMenuLayout();noWrites(raw,"clean menu save after icon-only use");require(ExteraConfig.getIconPacksLayout()==icons,"icon identity unaffected by menu refresh");
    }
    @SuppressWarnings({"rawtypes","unchecked"})
    static void contaminate(Cache c){
        c.visible.add(c.visible.get(0));c.visible.add(null);c.visible.add(999999);((List)c.visible).add("raw-string");((List)c.visible).add(42L);
        c.hidden.add(c.visible.get(0));c.hidden.add(DIV);c.hidden.add(null);((List)c.hidden).add("wrong-type");((List)c.hidden).add(9L);
    }
    static void invalidOnly(String action,boolean external){
        rawDefault(false);Cache c=cache();contaminate(c);if(external)nativeEdit("import");String raw=STORE.value;
        if(action.equals("get"))identity(c,"invalid-only effective clean getter refreshes");
        else if(action.equals("save"))ExteraConfig.saveMainMenuLayout();else ExteraConfig.sanitizeMenu();
        noWrites(raw,"invalid-only normalized-to-baseline edits do not create customization or overwrite native");canonical(c,"invalid-only raw/non-Integer entries removed from held lists");
        require(MainMenuLayout.isCustomized()==external,"invalid-only edits do not materialize default sentinel");
    }
    static void dirtyWrongTypes(){
        initial(ids(ARCH,SAVED),ids(PROFILE,CONTACTS),false);Cache c=cache();Collections.swap(c.visible,0,1);c.visible.add(DIV);contaminate(c);
        ExteraConfig.saveMainMenuLayout();equal(STORE.writes,1,"actual dirty representable edits survive raw non-Integer corruption");canonical(c,"raw non-Integer entries safely dropped");equal(c.visible,ids(SAVED,ARCH,DIV),"only legitimate dirty edits saved");
    }
    static void dirtyEquivalentNative(){
        initial(ids(ARCH,SAVED),ids(PROFILE,CONTACTS),false);Cache c=cache();nativeEdit("import");List<Integer> authoritativeV=MainMenuLayout.getLayout(),authoritativeH=MainMenuLayout.getHiddenItems();
        c.visible.clear();c.visible.addAll(authoritativeV);c.hidden.clear();c.hidden.addAll(authoritativeH);String raw=STORE.value;
        ExteraConfig.saveMainMenuLayout();noWrites(raw,"effective dirty draft already equals newer authoritative pair, must not write again");canonical(c,"equivalent native draft now marked clean");
        nativeEdit("editor");String newRaw=STORE.value;ExteraConfig.saveMainMenuLayout();noWrites(newRaw,"baseline updated after equivalent no-op save");canonical(c,"next native edit refreshes same refs");
    }
    static void oneSideConflict(){
        initial(ids(ARCH,SAVED),ids(PROFILE,CONTACTS),false);Cache c=cache();List<Integer> originalHidden=new ArrayList<>(c.hidden);Collections.swap(c.visible,0,1);
        List<Integer> changedHidden=new ArrayList<>(MainMenuLayout.getHiddenItems());Collections.reverse(changedHidden);MainMenuLayout.save(MainMenuLayout.getLayout(),changedHidden);STORE.writes=0;String external=STORE.value;
        identity(c,"one-side dirty holds full cached pair across native change");equal(c.hidden,originalHidden,"other cached side remains staged as legacy full-pair contract");noWrites(external,"dirty reads no write");
        ExteraConfig.saveMainMenuLayout();equal(STORE.writes,1,"one-side dirty explicit save wins full staged pair conflict");canonical(c,"one side explicit full-pair save");equal(c.visible,ids(SAVED,ARCH),"dirty visible reorder wins");equal(c.hidden,originalHidden,"full cached hidden side intentionally wins external reorder");
    }
    static void validSanitize(){
        initial(ids(ARCH,SAVED),ids(PROFILE,CONTACTS),false);Cache c=cache();String raw=STORE.value;Collections.swap(c.visible,0,1);
        ExteraConfig.sanitizeMenu();noWrites(raw,"valid canonical dirty draft remains unsaved, as legacy sanitize contract");equal(c.visible,ids(SAVED,ARCH),"valid dirty draft remains staged");
        ExteraConfig.loadConfig();noWrites(raw,"non-reload loadConfig also preserves pending valid draft");identity(c,"valid draft ArrayList identity");equal(c.visible,ids(SAVED,ARCH),"valid dirty retained after load");
        ExteraConfig.saveMainMenuLayout();equal(STORE.writes,1,"explicit save persists canonical staged edit once");canonical(c,"valid staged edit committed");
    }
    static void ensureAlreadyVisibleDirty(){
        initial(ids(ARCH,SETTINGS,SAVED),ids(PROFILE,CONTACTS),false);Cache c=cache();Collections.swap(c.visible,0,2);String raw=STORE.value;
        ExteraConfig.ensureSettingsVisibility();noWrites(raw,"already-visible Settings explicit helper does not implicitly consume valid dirty reorder");equal(c.visible,ids(SAVED,SETTINGS,ARCH),"dirty visible order retained");
        ExteraConfig.saveMainMenuLayout();equal(STORE.writes,1,"later explicit save persists reorder");canonical(c,"ensure retained staged order");
    }
    static void forcedSettingsInvalidOnly(){
        rawDefault(true);Cache c=cache();require(c.visible.get(c.visible.size()-1)==SETTINGS,"native hidden-bottom default Settings is last");c.visible.remove(Integer.valueOf(SETTINGS));c.hidden.add(SETTINGS);String raw=STORE.value;
        ExteraConfig.saveMainMenuLayout();noWrites(raw,"ineffective attempt to hide required Settings does not customize default");canonical(c,"Settings canonical reappears in original mutable visible list");
    }
    static void dirtyAfterBottomChange(){
        initial(ids(ARCH,SAVED),ids(SETTINGS,PROFILE),false);Cache c=cache();c.visible.add(DIV);nativeEdit("bottom");String raw=STORE.value;identity(c,"dirty edit survives bottom visibility policy change");noWrites(raw,"getter does not commit staged divider");
        ExteraConfig.saveMainMenuLayout();equal(STORE.writes,1,"dirty divider saved under current bottom policy");canonical(c,"forced Settings under new bottom policy");equal(c.visible,ids(ARCH,SAVED,DIV,SETTINGS),"dirty divider and newly mandatory Settings preserved");
    }
    static void iconDirtyMenu(){
        initial(ids(ARCH,SAVED),ids(PROFILE,CONTACTS),false);Cache c=cache();c.visible.add(DIV);String raw=STORE.value;ArrayList<String> icons=ExteraConfig.getIconPacksLayout();icons.add("pending-icon");
        ExteraConfig.saveIconPacksLayout();noWrites(raw,"icon-only explicit save leaves dirty menu unapplied");equal(c.visible,ids(ARCH,SAVED,DIV),"staged menu edit unaffected by icon save");
        ExteraConfig.saveMainMenuLayout();equal(STORE.writes,1,"later menu save commits pending divider");canonical(c,"menu save after icon-only save");
    }
    static void defaultCopy(){
        rawDefault(false);ArrayList<Integer> first=ExteraConfig.getDefaultMainMenuLayout(),second=ExteraConfig.getDefaultMainMenuLayout();require(first!=second,"public default accessor returns independent mutable copies");first.clear();require(!second.isEmpty(),"mutating default copy never changes next default result");Cache c=cache();canonical(c,"stored facade independent of default copy mutation");noWrites("","default copy mutation no customization");
    }
    static void cleanIterator(){
        rawDefault(false);Cache c=cache();Iterator<Integer> visible=c.visible.iterator(),hidden=c.hidden.iterator();Integer firstV=c.visible.get(0),firstH=c.hidden.get(0);
        identity(c,"same clean pair getters");ExteraConfig.saveMainMenuLayout();ExteraConfig.sanitizeMenu();ExteraConfig.loadConfig();
        equal(visible.next(),firstV,"unchanged clean getter/save must not invalidate held visible iterator");equal(hidden.next(),firstH,"unchanged clean getter/save must not invalidate held hidden iterator");noWrites("","same-content calls preserve default sentinel and iterators");
    }
    static void cleanLoad(){
        initial(ids(ARCH,SAVED),ids(PROFILE,CONTACTS),false);Cache c=cache();nativeEdit("import");String raw=STORE.value;
        ExteraConfig.loadConfig();noWrites(raw,"ordinary loadConfig refreshes clean facade without write");canonical(c,"clean load updates held refs before later getters");
    }
    static void ensureDirtyDuplicate(){
        initial(ids(ARCH,SETTINGS,SAVED),ids(PROFILE,CONTACTS),false);Cache c=cache();Collections.swap(c.visible,0,2);c.hidden.add(SETTINGS);c.hidden.add(SETTINGS);String raw=STORE.value;
        ExteraConfig.ensureSettingsVisibility();noWrites(raw,"already-visible Settings removes hidden duplicate draft entries without implicitly saving other dirty edits");
        equal(c.visible,ids(SAVED,SETTINGS,ARCH),"dirty unrelated reorder retained");require(!c.hidden.contains(SETTINGS),"explicit ensure removes every hidden duplicate of visible Settings from pending list");
        ExteraConfig.saveMainMenuLayout();equal(STORE.writes,1,"later explicit dirty commit once");canonical(c,"explicit ensure and later save canonicalized partition");
    }
    static void singlePolicyComparison(){
        MainTabsLayout.hidden=true;MainTabsLayout.alternating=true;MainTabsLayout.reads=0;
        try{require(MainMenuLayout.sameNormalizedLayout(ids(ARCH),ids(SETTINGS),ids(ARCH),ids(SETTINGS)),"same normalized pair under one captured bottom policy");equal(MainTabsLayout.reads,1,"effective dirty comparison queries bottom policy exactly once for both normalized pairs");}
        finally{MainTabsLayout.alternating=false;}
    }
    public static void main(String[] args){String s=args[0];switch(s){
        case "clean-default":cleanDefault();break;case "sanitize-dividers":sanitizeCleanDividers();break;case "clean-raw":cleanRawRepair();break;
        case "dirty-save":dirtySave(false);break;case "dirty-save-nav":dirtySave(true);break;case "dirty-sanitize":dirtySanitize(false);break;case "dirty-sanitize-nav":dirtySanitize(true);break;
        case "dirty-conflict":dirtyConflict();break;case "dirty-revert":dirtyThenRevert();break;case "ensure-settings":ensureSettings();break;case "ensure-existing-native":ensureExistingNative();break;
        case "reload":reloadIdentity();break;case "icon-separation":iconSeparation();break;case "icon-first":iconFirst();break;
        case "dirty-wrong-types":dirtyWrongTypes();break;case "dirty-equivalent-native":dirtyEquivalentNative();break;case "one-side-conflict":oneSideConflict();break;case "valid-sanitize":validSanitize();break;case "ensure-dirty-visible":ensureAlreadyVisibleDirty();break;
        case "forced-settings-no-op":forcedSettingsInvalidOnly();break;case "dirty-bottom-change":dirtyAfterBottomChange();break;case "icon-dirty-menu":iconDirtyMenu();break;case "default-copy":defaultCopy();break;
        case "clean-iterator":cleanIterator();break;case "clean-load":cleanLoad();break;case "ensure-dirty-duplicate":ensureDirtyDuplicate();break;case "single-policy-comparison":singlePolicyComparison();break;
        default:if(s.startsWith("invalid-only-")){String[] parts=s.split("-");invalidOnly(parts[2],parts[3].equals("external"));}else if(s.startsWith("clean-get-"))cleanExternal(s.substring(10),true);else if(s.startsWith("clean-save-"))cleanExternal(s.substring(11),false);else throw new AssertionError(s);
    }}
}
class ExteraConfig {
    //PRODUCTION_FIELDS
    static void ensureLoaded(){}static void migrateProxyConditions(){}
    //PRODUCTION_FACADE
}
class AppearanceConfig {static final ConfigItem mainMenuLayout=new ConfigItem();static void ensureLoaded(){}}
class ConfigItem {String value="";int writes;String String(){return value;}void setConfigString(String v){value=v;writes++;}}
class MainTabsLayout {static boolean hidden,alternating;static int reads;static boolean isBottomNavigationHidden(){reads++;boolean result=hidden;if(alternating)hidden=!hidden;return result;}}
class IconPacksConfig {static List<String> active=new ArrayList<>(List.of("default-icon"));static int gets,sets;static List<String> getActivePackIds(){gets++;return new ArrayList<>(active);}static void setActivePackIds(ArrayList<String> values){sets++;active=new ArrayList<>(values);}}
//PRODUCTION_LAYOUT
//PRODUCTION_ITEM
