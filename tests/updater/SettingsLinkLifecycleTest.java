import java.util.*;
import java.util.function.IntSupplier;

public class SettingsLinkLifecycleTest {
    static class View {
        final ArrayList<Runnable> work = new ArrayList<>();
        void post(Runnable r) { work.add(r); }
        void layout() { for (Runnable r : List.copyOf(work)) r.run(); work.clear(); }
    }
    static class RecyclerView { static final int NO_POSITION = -1; }
    static class ListView extends View {
        IntSupplier pending;
        void highlightRowAfterLayout(IntSupplier callback) { pending = callback; callback.getAsInt(); }
    }
    static class Manager {
        int last = -1;
        void scrollToPositionWithOffset(int pos, int offset) { last = pos; }
    }
    static class Fragment {
        boolean isFinished, inTransitionAnimation;
        boolean isFinishing() { return false; }
        void onViewCreated(View v) {}
        void onTransitionAnimationEnd(boolean open, boolean backward) { inTransitionAnimation = false; }
        void onFragmentDestroy() { isFinished = true; }
    }
    static class BaseNekoSettingsActivity extends Fragment {
        View fragmentView;
        boolean materialHeader;
        ListView listView;
        Manager layoutManager;
        BaseNekoSettingsActivity listAdapter;
        final Map<String, Integer> rowMap = new HashMap<>();
        int rowCount = 8, refreshed;
        int dp(int n) { return n; }
        void notifyDataSetChanged() { refreshed++; }
        boolean expandGroupFor(String key) {
            if (!"hidden".equals(key)) return false;
            rowMap.put(key, 6);
            return true;
        }
        void create() {
            fragmentView = new View();
            listView = new ListView();
            layoutManager = new Manager();
            listAdapter = this;
            onViewCreated(fragmentView);
            listView.layout();
        }
        // BASE
    }
    static class MateriallessSettingsActivity extends BaseNekoSettingsActivity {
        static final int PAGE_MAIN=0, PAGE_INTERFACE=1, PAGE_CHATS=2, PAGE_NOTIFICATIONS=3, PAGE_LOCAL_PREMIUM=4;
        final int page;
        MateriallessSettingsActivity() { this(PAGE_MAIN); }
        MateriallessSettingsActivity(int page) { this.page=page; }
        boolean presentFragment(MateriallessSettingsActivity target) { return false; }
        void buildRowsForSearch() { rowMap.put(new String[]{"interface", "inputPlate", "messageMotion", "pushServiceType", "localPremium"}[page], 2); }
        // NAVIGATION
    }
    static void expect(boolean b) { if (!b) throw new AssertionError(); }
    public static void main(String[] args) {
        MateriallessSettingsActivity screen = new MateriallessSettingsActivity(args[0].equals("rejected") ? 0 : 1);
        screen.buildRowsForSearch();
        int[] unknown = {0};
        Runnable failure = () -> unknown[0]++;
        if (args[0].equals("early")) {
            screen.scrollToRow("inputPlate",failure);
            screen.create();
            expect(screen.layoutManager.last == 2 && unknown[0]==0);
            return;
        }
        screen.create();
        switch(args[0]) {
            case "case":
                expect(MateriallessSettingsActivity.forRow("INPUTPLATE").page == 1);
                screen.scrollToRow("INPUTPLATE", failure);
                screen.listView.layout();
                expect(screen.layoutManager.last == 2 && unknown[0] == 0);
                screen.rowMap.put("inputPlate", 4);
                expect(screen.listView.pending.getAsInt() == 4);
                break;
            case "resolve":
                int index=0;
                for(String key:new String[]{"interface","inputPlate","messageMotion","pushServiceType","localPremium"}) {
                    var target=MateriallessSettingsActivity.forRow(key);
                    expect(target.page==index++);
                    target.scrollToRow(key,failure); target.create();
                    expect(target.layoutManager.last==2 && unknown[0]==0);
                }
                expect(MateriallessSettingsActivity.forRow(null).page==0);
                expect(MateriallessSettingsActivity.forRow("unavailable").page==0); break;
            case "rejected":
                screen.scrollToRow("inputPlate",failure);
                expect(unknown[0]==1); break;
            case "destroy":
                screen.scrollToRow("inputPlate",failure);
                screen.onFragmentDestroy(); screen.listView.layout();
                expect(screen.layoutManager.last==-1 && unknown[0]==0); break;
            case "recreate":
                screen.scrollToRow("inputPlate",failure);
                ListView old=screen.listView;
                screen.create(); old.layout();
                if(old.pending!=null) old.pending.getAsInt();
                expect(screen.layoutManager.last==-1); break;
            case "removed":
                screen.scrollToRow("inputPlate",failure); screen.listView.layout();
                screen.rowMap.clear();
                expect(screen.listView.pending.getAsInt()==-1); break;
            case "moved":
                screen.scrollToRow("inputPlate",failure); screen.listView.layout();
                screen.rowMap.put("inputPlate",4);
                expect(screen.listView.pending.getAsInt()==4 && screen.layoutManager.last==4); break;
            case "unknown":
                screen.scrollToRow("gone",failure); screen.listView.layout();
                expect(unknown[0]==1 && screen.layoutManager.last==-1); break;
            case "group":
                screen.scrollToRow("hidden",failure); screen.listView.layout();
                expect(screen.layoutManager.last==6 && screen.refreshed==1); break;
            case "transition":
                screen.inTransitionAnimation = true;
                screen.scrollToRow("inputPlate",failure); screen.listView.layout();
                expect(screen.layoutManager.last==-1);
                screen.onTransitionAnimationEnd(true,false); screen.listView.layout();
                expect(screen.layoutManager.last==2 && screen.listView.pending.getAsInt()==2 && unknown[0]==0); break;
            case "latest":
                screen.scrollToRow("gone",failure); screen.scrollToRow("inputPlate",failure); screen.listView.layout();
                expect(unknown[0]==0 && screen.layoutManager.last==2); break;
        }
    }
}
