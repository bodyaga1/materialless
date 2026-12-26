import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.IntPredicate;
import app.exteraless.drawer.MainMenuItem;

/** Actual overflow and drawer rendering paths, synthetic availability and UI sinks only. */
public class MainMenuGapMatrixFixture {
    static final int DIV = MainMenuItem.DIVIDER.getId();
    static final int GROUP = MainMenuItem.NEW_GROUP.getId();
    static final int WALLET = MainMenuItem.WALLET.getId();
    static final int ARCHIVE = MainMenuItem.ARCHIVE.getId();
    static final int BOTS = MainMenuItem.BOTS.getId();
    static final int PLUGINS = MainMenuItem.PLUGINS.getId();
    static final int SETTINGS = MainMenuItem.SETTINGS.getId();
    static final int SAVED = MainMenuItem.SAVED.getId();
    static final int GAP = Integer.MIN_VALUE, PREFIX = Integer.MAX_VALUE;
    static final MainMenuHelper.MenuContext CTX = MainMenuHelper.createMenuContext(2, new BaseFragment());
    static int checks;
    static void require(boolean value,String label) { if (!value) throw new AssertionError(label); }
    static void equal(Object actual,Object expected,String label) {
        if (!Objects.equals(actual,expected)) throw new AssertionError(label+": expected "+expected+", got "+actual);
    }
    static List<Integer> ids(Integer... values) { return Arrays.asList(values); }
    static Set<Integer> set(Integer... values) { return new HashSet<>(ids(values)); }
    static String label(List<Integer> layout,Set<Integer> available,Set<Integer> skipped) {
        return "layout="+layout+" available="+available+" skipped="+skipped;
    }
    static List<Integer> expectedGroups(List<Integer> layout, Set<Integer> available, Set<Integer> skipped) {
        // Independent oracle: choose successful groups first, then examine the
        // interval between consecutive successful groups for at least one
        // configured separator. Never emit anything before/after that pair.
        List<Integer> positions = new ArrayList<>();
        for (int i=0;i<layout.size();i++) {
            Integer id=layout.get(i);
            if(id!=null && id!=DIV && available.contains(id) && !skipped.contains(id)) positions.add(i);
        }
        List<Integer> expected = new ArrayList<>();
        for(int i=0;i<positions.size();i++) {
            if(i>0 && layout.subList(positions.get(i-1)+1,positions.get(i)).contains(DIV)) expected.add(GAP);
            expected.add(layout.get(positions.get(i)));
        }
        return expected;
    }
    static List<Integer> shape(List<Row> rows) {
        List<Integer> groups = new ArrayList<>();
        for(Row row:rows) {
            // Bot/plugin groups may emit several rows. Collapse only repeated
            // ordinary group IDs; preserve every gap event so duplicates fail.
            if(row.group==GAP || groups.isEmpty() || groups.get(groups.size()-1)!=row.group) groups.add(row.group);
        }
        return groups;
    }
    static List<String> expectedRows(List<Integer> groups, boolean drawer, int plugins, int bots) {
        List<String> result = new ArrayList<>();
        for(int id:groups) {
            if(id==GAP) result.add("gap");
            else if(id==BOTS) for(int i=0;i<bots;i++) result.add("g"+BOTS+":bot"+i);
            else { result.add("g"+id+":main"); if(drawer && id==PLUGINS) for(int i=0;i<plugins;i++) result.add("g"+PLUGINS+":plugin"+i); }
        }
        return result;
    }
    static List<String> rowLabels(List<Row> rows) {
        List<String> result=new ArrayList<>();for(Row row:rows)result.add(row.text);return result;
    }
    static void compare(List<Integer> layout,Set<Integer> available,Set<Integer> skipped,int pluginCount,int botCount,boolean withPrefix) {
        String label = label(layout,available,skipped);
        MenuEnvironment.configure(available,pluginCount,botCount);
        MainMenuLayout.layout=layout;
        ItemOptions overflow=new ItemOptions();
        if(withPrefix) overflow.add(0,"prefix",()->{});
        Map<Integer,Integer> skipCalls=new HashMap<>();
        MainMenuHelper.addConfiguredItemOptions(overflow,CTX,id->{skipCalls.merge(id,1,Integer::sum);return skipped.contains(id);});
        List<Row> actual=overflow.rows.subList(withPrefix?1:0,overflow.rows.size());
        if(withPrefix) equal(overflow.rows.get(0).group,PREFIX,label+" pre-existing outer menu row unchanged");
        List<Integer> expected=expectedGroups(layout,available,skipped);
        equal(shape(actual),expected,label+" overflow deferred separator group shape");
        equal(rowLabels(actual),expectedRows(expected,false,pluginCount,botCount),label+" overflow row order/count");
        // Skipped rows must not resolve; non-skipped branch decisions occur
        // once, even when a pending gap is waiting for a later successful row.
        for(Integer id:layout) if(id!=null && id!=DIV) equal(skipCalls.get(id),1,label+" skip check exactly once for "+id);
        Set<Integer> requested=new HashSet<>(layout);requested.removeAll(skipped);requested.remove(null);requested.remove(DIV);
        for(Integer id:requested) {
            if(id==BOTS || (id==ARCHIVE && !available.contains(ARCHIVE)) || MainMenuItem.getById(id)==null) continue;
            equal(MenuEnvironment.resolutions.get(id),1,label+" ordinary/group resolver exactly once for "+id);
        }
        for(int id:skipped) require(!MenuEnvironment.resolutions.containsKey(id),label+" no resolution for skipped "+id);
        equal(MenuEnvironment.archiveChecks,requested.contains(ARCHIVE)?1:0,label+" archived chat availability queried at most once");
        equal(MenuEnvironment.botChecks,requested.contains(BOTS)?1:0,label+" bot list prepared once");
        equal(MenuEnvironment.pluginChecks,requested.contains(PLUGINS)&&available.contains(PLUGINS)?1:0,label+" plugin list prepared once");
        boolean hasSubmenu=expected.contains(PLUGINS)&&pluginCount>0;
        equal(overflow.swipebacks.size(),hasSubmenu?1:0,label+" plugin submenu count");
        if(hasSubmenu) {
            List<String> submenu=new ArrayList<>();submenu.add("back");submenu.add("gap");
            for(int i=0;i<pluginCount;i++)submenu.add("g"+PLUGINS+":plugin"+i);
            equal(rowLabels(overflow.swipebacks.get(0).rows),submenu,label+" plugin submenu preserves internal separator and row order");
        }
        equal(MenuEnvironment.actionsRun,0,label+" overflow rendering cannot execute click/long-click action");
        // Drawer does not implement a skip predicate. Apply the same explicit
        // layout exclusion on its input, preserving all divider occurrences.
        MenuEnvironment.configure(available,pluginCount,botCount);
        List<Integer> effective=new ArrayList<>();
        for(Integer id:layout) if(id==null || id==DIV || !skipped.contains(id)) effective.add(id);
        MainMenuLayout.layout=effective;
        DrawerMenuView drawer=new DrawerMenuView();drawer.rebuildMenu(CTX.currentAccount(),CTX.fragment());
        equal(shape(drawer.container.rows),expected,label+" actual drawer deferred gap shape matches overflow");
        equal(rowLabels(drawer.container.rows),expectedRows(expected,true,pluginCount,botCount),label+" actual drawer row order/count");
        equal(MenuEnvironment.drawerAppends,1,label+" unchanged external drawer plugin append hook");
        equal(MenuEnvironment.actionsRun,0,label+" rendering cannot execute click/long-click action");
        checks++;
    }
    static void knownCases() {
        compare(ids(GROUP,DIV,WALLET),set(GROUP),set(),0,0,true); // original trailing gap
        compare(ids(GROUP,DIV,WALLET,DIV,SAVED),set(GROUP,SAVED),set(),0,0,true); // original adjacent double gap
        compare(ids(DIV,DIV,WALLET,DIV,GROUP,DIV,DIV,ARCHIVE,DIV,DIV),set(GROUP),set(),0,0,true);
        compare(ids(GROUP,DIV,ARCHIVE,DIV,BOTS,DIV,PLUGINS,DIV,WALLET,DIV,SAVED),set(GROUP,SAVED),set(),0,0,false);
        compare(ids(GROUP,DIV,BOTS,DIV,PLUGINS,DIV,SETTINGS),set(GROUP,BOTS,PLUGINS,SETTINGS),set(),2,3,true);
        compare(ids(GROUP,DIV,BOTS,DIV,PLUGINS,DIV,SETTINGS),set(GROUP,BOTS,PLUGINS,SETTINGS),set(BOTS,SETTINGS),2,3,true);
        compare(ids(DIV,BOTS,DIV,PLUGINS,DIV),set(BOTS,PLUGINS),set(),0,2,false);
        compare(ids(GROUP,DIV,PLUGINS,DIV,SAVED),set(GROUP,PLUGINS,SAVED),set(),0,0,false);
        compare(ids(GROUP,DIV,999999,null,DIV,SAVED),set(GROUP,SAVED),set(),0,0,true);
        compare(ids(DIV,999999,null,DIV),set(),set(),0,0,true);
        compare(ids(),set(),set(),0,0,true);
    }
    static void nullActionBranch() {
        // Real helper also rejects a non-null MenuItemInfo with null click.
        // Actual drawer would display that synthetic passive item, so test
        // overflow separately rather than force parity where API differs.
        MenuEnvironment.configure(set(GROUP,WALLET,SAVED),0,0);MenuEnvironment.noClick.add(WALLET);
        MainMenuLayout.layout=ids(GROUP,DIV,WALLET,DIV,SAVED);
        ItemOptions io=new ItemOptions();MainMenuHelper.addConfiguredItemOptions(io,CTX);
        equal(shape(io.rows),ids(GROUP,GAP,SAVED),"null-click resolver result defers the gap until later actual row");
        equal(MenuEnvironment.resolutions.get(WALLET),1,"null-click row resolved once");
        MainMenuLayout.layout=ids(GROUP,DIV,WALLET);
        io=new ItemOptions();MainMenuHelper.addConfiguredItemOptions(io,CTX);
        equal(shape(io.rows),ids(GROUP),"null-click trailing row cannot emit gap");
        checks+=2;
    }
    static void contextAndPublicPlugin() {
        MenuEnvironment.configure(set(GROUP,PLUGINS),2,0);
        MainMenuLayout.layout=ids(GROUP,DIV,PLUGINS);
        ItemOptions absentContext=new ItemOptions();absentContext.context=null;
        MainMenuHelper.addConfiguredItemOptions(null,CTX);
        MainMenuHelper.addConfiguredItemOptions(absentContext,CTX);
        require(!MainMenuHelper.addPluginsMenuItem(null,CTX),"public plugin entry rejects absent ItemOptions");
        require(!MainMenuHelper.addPluginsMenuItem(absentContext,CTX),"public plugin entry rejects absent context");
        require(absentContext.rows.isEmpty()&&absentContext.swipebacks.isEmpty(),"absent context must emit no gaps or rows");
        require(MenuEnvironment.resolutions.isEmpty()&&MenuEnvironment.pluginChecks==0,"absent context must not resolve or create submenu");
        for(int count:new int[]{0,2}){
            MenuEnvironment.configure(set(PLUGINS),count,0);
            ItemOptions existing=new ItemOptions();existing.add(0,"prefix",()->{});
            require(MainMenuHelper.addPluginsMenuItem(existing,CTX),"existing public two-argument plugin entry succeeds");
            equal(shape(existing.rows),ids(PREFIX,PLUGINS),"public plugin entry never introduces outer gap by itself");
            equal(existing.swipebacks.size(),count>0?1:0,"public plugin submenu/fallback unchanged");
        }
        MenuEnvironment.configure(set(),0,0);
        ItemOptions unavailable=new ItemOptions();unavailable.add(0,"prefix",()->{});
        require(!MainMenuHelper.addPluginsMenuItem(unavailable,CTX),"unavailable public plugin entry reports no row");
        equal(shape(unavailable.rows),ids(PREFIX),"public plugin absence does not mutate prior rows");
        checks+=5;
    }
    static void matrix() {
        int[] candidates={GROUP,WALLET,ARCHIVE,BOTS,PLUGINS};
        // Exhaust all ordered triples, independent group availability and skip
        // masks, every divider placement including beginning/end. Alternate
        // one/two adjacent dividers without increasing equivalent cases.
        for(int a:candidates)for(int b:candidates)for(int c:candidates){
            if(a==b || b==c || a==c)continue;
            int[] groups={a,b,c};
            for(int gaps=0;gaps<16;gaps++){
                List<Integer> layout=new ArrayList<>();
                for(int slot=0;slot<=3;slot++){
                    if((gaps&(1<<slot))!=0){layout.add(DIV);if(((gaps+slot)&1)==0)layout.add(DIV);}
                    if(slot<3)layout.add(groups[slot]);
                }
                for(int present=0;present<8;present++)for(int skip=0;skip<8;skip++){
                    Set<Integer> available=new HashSet<>(),skipped=new HashSet<>();
                    for(int i=0;i<3;i++){if((present&(1<<i))!=0)available.add(groups[i]);if((skip&(1<<i))!=0)skipped.add(groups[i]);}
                    int pc=available.contains(PLUGINS)?(((gaps+present+skip)&1)==0?0:2):0;
                    int bc=available.contains(BOTS)?(((gaps+present)&1)==0?1:3):0;
                    compare(layout,available,skipped,pc,bc,((gaps+skip)&1)==0);
                }
            }
        }
    }
    public static void main(String[] args) {
        switch(args[0]){case "known":knownCases();break;case "matrix":matrix();break;case "null-action":nullActionBranch();break;case "context-public-plugin":contextAndPublicPlugin();break;default:throw new AssertionError(args[0]);}
        require(checks>0,"fixture must run actual menu cases");System.out.println("verified "+checks+" menu cases");
    }
}

class MenuEnvironment {
    static Set<Integer> available, noClick;
    static Map<Integer,Integer> resolutions;
    static int pluginCount,botCount,archiveChecks,botChecks,pluginChecks,drawerAppends,actionsRun;
    static void configure(Set<Integer> avail,int plugins,int bots){available=new HashSet<>(avail);noClick=new HashSet<>();resolutions=new HashMap<>();pluginCount=plugins;botCount=bots;archiveChecks=botChecks=pluginChecks=drawerAppends=actionsRun=0;}
    static Runnable action(){return ()->actionsRun++;}
    static MainMenuHelper.MenuItemInfo resolve(int id){resolutions.merge(id,1,Integer::sum);if(!available.contains(id))return null;return new MainMenuHelper.MenuItemInfo(id,"g"+id+":main",noClick.contains(id)?null:action(),action());}
    static List<MainMenuHelper.AttachMenuBotInfo> bots(){botChecks++;List<MainMenuHelper.AttachMenuBotInfo> result=new ArrayList<>();for(int i=0;i<botCount;i++){TLRPC.TL_attachMenuBot bot=new TLRPC.TL_attachMenuBot("g"+MainMenuGapMatrixFixture.BOTS+":bot"+i);result.add(new MainMenuHelper.AttachMenuBotInfo(0,bot.short_name,bot,action(),action()));}return result;}
}
class MainMenuLayout {static List<Integer> layout;static List<Integer> getLayout(){return layout;}}
class BaseFragment {}
class TLRPC {static class TL_attachMenuBot{final String short_name;TL_attachMenuBot(String name){short_name=name;}}}
class MenuInjector {
    static List<MainMenuHelper.MenuItemInfo> mainMenuItems(int account,BaseFragment fragment){MenuEnvironment.pluginChecks++;List<MainMenuHelper.MenuItemInfo> result=new ArrayList<>();for(int i=0;i<MenuEnvironment.pluginCount;i++)result.add(new MainMenuHelper.MenuItemInfo(0,"g"+MainMenuGapMatrixFixture.PLUGINS+":plugin"+i,MenuEnvironment.action(),null));return result;}
    static void appendDrawerItems(Container container,int account,Runnable listener){MenuEnvironment.drawerAppends++;}
}
class LocaleController {static String getString(int resource){return "back";}}
class R {static class drawable{static final int ic_ab_back=1,msg_arrowright=2,msg_plugins=3;}static class string{static final int Back=4;}}
class Row {final int group;final String text;Row(int group,String text){this.group=group;this.text=text;}static Row fromText(CharSequence text){String s=text.toString();if(s.equals("prefix"))return new Row(MainMenuGapMatrixFixture.PREFIX,s);if(s.equals("back"))return new Row(0,s);return new Row(Integer.parseInt(s.substring(1,s.indexOf(':'))),s);}}
class ActionBarMenuSubItem {void setRightIcon(int icon){}void setOnLongClickListener(java.util.function.Predicate<View> listener){}}
class ItemOptions {
    Object context=new Object();Object getContext(){return context;}
    final List<Row> rows=new ArrayList<>();final List<ItemOptions> swipebacks=new ArrayList<>();
    final ActionBarMenuSubItem last=new ActionBarMenuSubItem();
    ItemOptions add(int icon,CharSequence text,Runnable action){rows.add(Row.fromText(text));return this;}
    ItemOptions addGap(){rows.add(new Row(MainMenuGapMatrixFixture.GAP,"gap"));return this;}
    ItemOptions addGapIf(boolean yes){if(yes)addGap();return this;}
    ItemOptions addBot(TLRPC.TL_attachMenuBot bot,Runnable click,Runnable longClick){rows.add(Row.fromText(bot.short_name));return this;}
    ItemOptions makeSwipeback(){ItemOptions child=new ItemOptions();swipebacks.add(child);return child;}
    ActionBarMenuSubItem getLast(){return rows.isEmpty()||rows.get(rows.size()-1).group==MainMenuGapMatrixFixture.GAP?null:last;}
    void closeSwipeback(){}void openSwipeback(ItemOptions nested){}void dismiss(){}
}
class View {View(Object context){}void setBackgroundColor(int color){}void setOnClickListener(java.util.function.Consumer<View> click){}void setOnLongClickListener(java.util.function.Predicate<View> click){}}
class DrawerMenuItemView extends View {Row row;DrawerMenuItemView(Object ctx){super(ctx);}void setMenuItem(int id,int account,int icon,CharSequence text){row=new Row(id,text.toString());}}
class Container {final List<Row> rows=new ArrayList<>();void addView(View view){rows.add(((DrawerMenuItemView)view).row);}void addView(View divider,Object params){rows.add(new Row(MainMenuGapMatrixFixture.GAP,"gap"));}}
class Theme {static int getDividerColor(Object ignored){return 0;}}
class DrawerMenuView {
    final Container container=new Container();Runnable onItemClick;
    void clearMenu(){container.rows.clear();}Object getContext(){return this;}Object createDividerLayoutParams(){return new Object();}
    //ACTUAL_DRAWER_REBUILD
}
class MainMenuHelper {
    //ACTUAL_RECORDS
    static MenuItemInfo resolveMenuItem(int id,MenuContext ctx){return MenuEnvironment.resolve(id);}
    static boolean hasArchivedChats(int account){MenuEnvironment.archiveChecks++;return MenuEnvironment.available.contains(MainMenuGapMatrixFixture.ARCHIVE);}
    static List<AttachMenuBotInfo> getAttachMenuBotItems(MenuContext ctx){return MenuEnvironment.bots();}
    //ACTUAL_HELPER_PATHS
}
