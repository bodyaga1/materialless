import java.util.*;
import java.util.function.IntSupplier;

public class SettingsSearchNavigationTest {
    static class Context {}
    static class LaunchActivity {
        static BaseFragment fragment;
        static BaseFragment getLastFragment() { return fragment; }
    }
    static class BaseFragment {
        Context getParentActivity() { return new Context(); }
        boolean isFinished, finishing;
        int cleared;
        int currentAccount=7;
        int resumes;
        Object fragmentView;
        void clearViews() { cleared++; fragmentView=null; }
        public void onResume() { resumes++; }
        // PRODUCTION_RESET
        // PRODUCTION_ACCOUNT
    }
    static class SettingsSearchResult {
        final Runnable open;
        SettingsSearchResult(int id, String title, String first, String second, int icon, Runnable open) { this.open=open; }
    }
    interface Callback { void presentFragment(BaseFragment screen); }
    static class AndroidUtilities { static int dp(int value){return value;} static void runOnUIThread(Runnable task){task.run();} }
    static class R { static class drawable { static int msg_home=1,msg_reorder=2; } }
    static class LinearLayoutManager {
        int position=-1;
        void scrollToPositionWithOffset(int value,int offset){position=value;}
    }
    static class RecyclerView { static final int NO_POSITION = -1; }
    static class RecyclerListView {
        final LinearLayoutManager manager=new LinearLayoutManager();
        Object getLayoutManager(){return manager;}
        void highlightRow(IntSupplier target){target.getAsInt();}
        void highlightRowAfterLayout(IntSupplier target){target.getAsInt();}
    }
    static class Row {
        int type; String title, key;
        Row(int type, String title) { this(type,title,title); }
        Row(int type, String title, String key) { this.type=type; this.title=title; this.key=key; }
    }
    static class SearchScreen extends BaseFragment {
        static final int T_SWITCH=1,T_VALUE=2,T_ORDER=4;
        final ArrayList<Row> rows=new ArrayList<>();
        final RecyclerListView listView=new RecyclerListView();
        // The current production route delegates to LinkedSettingsRow; a
        // host adapter resolves the supplier then records the requested row.
        final LinkedRow linkedRow=new LinkedRow();
        final class LinkedRow {
            int requests, resumes;
            void request(IntSupplier supplier,Object callback) {
                requests++;
                int target=supplier.getAsInt();
                if (target!=RecyclerView.NO_POSITION) listView.manager.scrollToPositionWithOffset(target,0);
            }
            void resume() { resumes++; }
        }
        void buildRows(){rows.clear();rows.add(new Row(0,"Header"));rows.add(new Row(T_SWITCH,"Switch","switch_key"));rows.add(new Row(T_VALUE,"Value","value_key"));}
        String tr(String ru,String en){return en;}
    }
    static class FloatingDockSettingsActivity extends SearchScreen {
        static final int PAGE_MAIN=0, PAGE_SIZE=1, PAGE_SEARCH=2, PAGE_COLORS=3, PAGE_BEHAVIOR=4, PAGE_LABELS=5;
        final int page;
        String pendingRowKey;
        Object adapter;
        void openPendingImport() {}
        void refresh() {}
        // DOCK_LIFECYCLE_PRODUCTION
        // PRODUCTION_DOCK
    }
    static class MslConfig {
        // MSL_KEYS
    }
    static class MaterialSettingsListActivity extends SearchScreen {
        @Override void buildRows(){rows.clear();rows.add(new Row(0,"Header"));rows.add(new Row(T_SWITCH,"Dividers",MslConfig.KEY_DIVIDERS));rows.add(new Row(T_VALUE,"Style","style"));}
        // PRODUCTION_LIST
    }
    static void verifyLegacyList(SearchScreen screen,ArrayList<SettingsSearchResult> results) {
        if(results.size()!=2)throw new AssertionError("Search must include both actionable rows");
        results.get(0).open.run();
        if(screen.listView.manager.position!=1)throw new AssertionError("First result targets the wrong row");
        screen.isFinished=screen.finishing=true;
        results.get(1).open.run();
        if(screen.isFinished||screen.finishing)throw new AssertionError("Search reopened a finished fragment");
        if(screen.cleared!=1)throw new AssertionError("Finished views were not cleared before reuse");
        if(screen.listView.manager.position!=2)throw new AssertionError("Repeated search targets the wrong row");
    }
    static FloatingDockSettingsActivity openDock(ArrayList<SettingsSearchResult> results, int resultIndex,
                   List<BaseFragment> presented, FloatingDockSettingsActivity index, String key, int account) {
        int previous=presented.size();
        results.get(resultIndex).open.run();
        if(presented.size()!=previous+1)throw new AssertionError("Search did not present exactly one screen");
        if(!(presented.get(previous) instanceof FloatingDockSettingsActivity dock))throw new AssertionError("Search did not present a native dock screen");
        if(dock==index || presented.subList(0,previous).contains(dock))throw new AssertionError("Search reused an existing dock screen");
        if(dock.page!=index.page || !key.equals(dock.pendingRowKey))throw new AssertionError("Search opened the wrong page or row key");
        if(dock.getCurrentAccount()!=account)throw new AssertionError("Search lost the current account");
        if(dock.listView.manager.position!=RecyclerView.NO_POSITION)throw new AssertionError("Search scrolled before the target view was created");
        dock.buildRows();
        // Give the fresh screen different row positions than the index to prove
        // that the live key is resolved instead of reusing a captured index.
        dock.rows.add(1,new Row(0,"New header"));
        var target=dock.rows.stream().filter(row->key.equals(row.key)).findFirst().orElseThrow();
        dock.onResume();
        if(dock.listView.manager.position!=dock.rows.indexOf(target))throw new AssertionError("Resumed dock did not focus the live matching row");
        if(dock.pendingRowKey!=null || dock.linkedRow.requests!=1 || dock.linkedRow.resumes!=1 || dock.resumes!=1)throw new AssertionError("Pending dock route not consumed exactly once on resume");
        dock.listView.manager.position=0;
        dock.onResume();
        if(dock.listView.manager.position!=0 || dock.linkedRow.requests!=1 || dock.linkedRow.resumes!=2 || dock.resumes!=2)throw new AssertionError("Subsequent resume repeated the search scroll");
        return dock;
    }
    public static void main(String[] args) {
        List<BaseFragment> presented=new ArrayList<>();
        Callback callback=screen->{
            if(screen.isFinished||screen.finishing)throw new AssertionError("Search presented a finished fragment");
            screen.fragmentView=new Object();
            presented.add(screen);
        };
        ArrayList<SettingsSearchResult> dockResults=new ArrayList<>(),listResults=new ArrayList<>();
        FloatingDockSettingsActivity dock=new FloatingDockSettingsActivity();
        dock.addSearchResults(dockResults,callback);
        if(dockResults.size()!=2)throw new AssertionError("Search must include both actionable dock rows");
        var first=openDock(dockResults,0,presented,dock,"switch_key",7);
        first.isFinished=first.finishing=true;
        dock.isFinished=dock.finishing=true;
        LaunchActivity.fragment = new BaseFragment();
        LaunchActivity.fragment.setCurrentAccount(17);
        var second=openDock(dockResults,1,presented,dock,"value_key",17);
        if(!dock.isFinished || !dock.finishing || dock.cleared!=0 || !first.isFinished || !first.finishing || first.cleared!=0)
            throw new AssertionError("Search mutated a finished dock fragment instead of replacing it");
        second.isFinished=second.finishing=true;
        LaunchActivity.fragment.setCurrentAccount(23);
        openDock(dockResults,0,presented,dock,"switch_key",23);
        FloatingDockSettingsActivity searchPage=new FloatingDockSettingsActivity(FloatingDockSettingsActivity.PAGE_SEARCH);
        dockResults.clear();
        searchPage.addSearchResults(dockResults, callback);
        openDock(dockResults,1,presented,searchPage,"value_key",23);
        MaterialSettingsListActivity list=new MaterialSettingsListActivity();list.addSearchResults(listResults,callback);verifyLegacyList(list,listResults);
        System.out.println("Repeated settings search navigation: all checks passed");
    }
}
