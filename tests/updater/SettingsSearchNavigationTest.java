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
        void clearViews() { cleared++; }
        // PRODUCTION_RESET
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
    static class Row { int type; String title, key; Row(int type, String title) { this.type = type; this.title = this.key = title; } }
    static class SearchScreen extends BaseFragment {
        static final int T_SWITCH=1,T_VALUE=2,T_ORDER=4;
        int page;
        final ArrayList<Row> rows=new ArrayList<>();
        final RecyclerListView listView=new RecyclerListView();
        // The current production route delegates to LinkedSettingsRow; a
        // host adapter resolves the supplier then records the requested row.
        final LinkedRow linkedRow=new LinkedRow();
        final class LinkedRow {
            void request(IntSupplier supplier,Object callback) {
                int target=supplier.getAsInt();
                if (target!=RecyclerView.NO_POSITION) listView.manager.scrollToPositionWithOffset(target,0);
            }
        }
        void buildRows(){rows.clear();rows.add(new Row(0,"Header"));rows.add(new Row(T_SWITCH,"Switch"));rows.add(new Row(T_VALUE,"Value"));}
        String tr(String ru,String en){return en;}
    }
    static class FloatingDockSettingsActivity extends SearchScreen {
        static final int PAGE_SIZE=1, PAGE_SEARCH=2, PAGE_COLORS=3, PAGE_BEHAVIOR=4, PAGE_LABELS=5;
        // PRODUCTION_DOCK
    }
    static class FloatingDockStudio {
        static class StudioActivity extends BaseFragment {
            final String page, key;
            StudioActivity(String page, String key) {this.page = page; this.key = key;}
        }
    }
    static class MaterialSettingsListActivity extends SearchScreen {
        // PRODUCTION_LIST
    }
    static void verify(SearchScreen screen,ArrayList<SettingsSearchResult> results) {
        if(results.size()!=2)throw new AssertionError("Search must include both actionable rows");
        results.get(0).open.run();
        if(screen.listView.manager.position!=1)throw new AssertionError("First result targets the wrong row");
        screen.isFinished=screen.finishing=true;
        results.get(1).open.run();
        if(screen.isFinished||screen.finishing)throw new AssertionError("Search reopened a finished fragment");
        if(screen.cleared!=1)throw new AssertionError("Finished views were not cleared before reuse");
        if(screen.listView.manager.position!=2)throw new AssertionError("Repeated search targets the wrong row");
    }
    public static void main(String[] args) {
        Callback callback=screen->{if(screen.isFinished||screen.finishing)throw new AssertionError("Search presented a finished fragment");};
        ArrayList<SettingsSearchResult> dockResults=new ArrayList<>(),listResults=new ArrayList<>();
        FloatingDockSettingsActivity dock=new FloatingDockSettingsActivity();
        ArrayList<BaseFragment> opened=new ArrayList<>();
        dock.addSearchResults(dockResults, opened::add);
        dockResults.get(0).open.run();
        dockResults.get(1).open.run();
        if (!(opened.get(0) instanceof FloatingDockStudio.StudioActivity first) ||
            !(opened.get(1) instanceof FloatingDockStudio.StudioActivity second) || first == second ||
            !"home".equals(first.page) || !"Switch".equals(first.key) || !"Value".equals(second.key))
            throw new AssertionError("Dock search must open a new Studio at each exact setting");
        dock.page = FloatingDockSettingsActivity.PAGE_SEARCH;
        dockResults.clear();
        dock.addSearchResults(dockResults, opened::add);
        dockResults.get(1).open.run();
        if (!(opened.get(2) instanceof FloatingDockStudio.StudioActivity search) || !"search".equals(search.page) || !"Value".equals(search.key))
            throw new AssertionError("Wrong Studio page or key");
        MaterialSettingsListActivity list=new MaterialSettingsListActivity();list.addSearchResults(listResults,callback);verify(list,listResults);
        System.out.println("Repeated settings search navigation: all checks passed");
    }
}
