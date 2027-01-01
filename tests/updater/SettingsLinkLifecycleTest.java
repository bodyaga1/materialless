import java.util.*;
import java.util.function.IntSupplier;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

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
    static class UserConfig {
        static int selectedAccount;
        static class AccountSession { long userId=101; }
        AccountSession session = new AccountSession();
        AccountSession getAccountSession() { return session; }
        boolean premium;
        boolean isPremium(){return premium;}
        boolean matchesAccountSession(AccountSession expected) { return session == expected && expected.userId > 0; }
        long getClientUserId() { return session.userId; }
    }
    static class SettingsRowScroll {
        final ListView list;
        final Manager manager;
        final IntSupplier position;
        boolean cancelled;
        SettingsRowScroll(ListView list, Manager manager, IntSupplier position) {
            this.list=list;this.manager=manager;this.position=position;
            list.highlightRowAfterLayout(() -> {
                int row=cancelled ? -1 : position.getAsInt();
                if (row>=0) manager.last=row;
                return row;
            });
        }
        void cancel(){cancelled=true;}
    }
    static class Fragment {
        final UserConfig userConfig=new UserConfig();
        int account;
        int getCurrentAccount(){return account;}
        UserConfig getUserConfig(){return userConfig;}
        boolean isFinished, inTransitionAnimation, paused;
        boolean isPaused(){return paused;}
        void onPause(){paused=true;}
        void clearViews(){}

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
        final Map<Integer, String> rowMapReverse = new HashMap<>();
        int rowCount = 8, refreshed;
        int dp(int n) { return n; }
        void notifyDataSetChanged() { refreshed++; }
        boolean groupExpanded;
        void updateRows() {
            if (groupExpanded) rowMap.put("hidden", 6);
            else rowMap.remove("hidden");
        }
        void create() {
            fragmentView = new View();
            listView = new ListView();
            layoutManager = new Manager();
            listAdapter = this;
            onViewCreated(fragmentView);
            listView.layout();
        }
        // ADD_ROWS
        // BASE
    }
    static class MateriallessSettingsActivity extends BaseNekoSettingsActivity {
        static final int PAGE_MAIN=0, PAGE_INTERFACE=1, PAGE_CHATS=2, PAGE_NOTIFICATIONS=3, PAGE_LOCAL_PREMIUM=4;
        final int page;
        MateriallessSettingsActivity() { this(PAGE_MAIN); }
        MateriallessSettingsActivity(int page) { this.page=page; }
        boolean presentFragment(MateriallessSettingsActivity target) { return false; }
        @Override protected List<CollapsibleGroup> collapsibleGroups() {
            return List.of(new CollapsibleGroup(() -> groupExpanded, value -> groupExpanded = value));
        }
        void buildRowsForSearch() { rowMap.put(new String[]{"interface", "inputPlate", "messageMotion", "pushServiceType", "localPremium"}[page], 2); }
        // NAVIGATION
    }
    static class OpenExteraChatsActivity extends BaseNekoSettingsActivity {
        static final int SCREEN_CHATS = 0, SCREEN_HIDING = 3;
        final int screen = SCREEN_HIDING;
        boolean hideAiExpanded, hideSettingsExpanded, hideReactionsExpanded, premiumElementsExpanded;
        boolean repliesExpanded, unlimitedExpanded, quickTransitionExpanded;
        // The link lifecycle probe uses visible rows, not legacy search indexing.
        private boolean legacySearchRows;
        protected final boolean legacySearchOrder() { return legacySearchRows; }
        final boolean premium;
        OpenExteraChatsActivity(boolean premium) { this.premium = premium; userConfig.premium=premium; updateRows(); }
        @Override protected void updateRows() {
            rowCount = 0;
            rowMap.clear(); rowMapReverse.clear();
            updateHidingRows();
        }
        // HIDING_ROWS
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
            case "groupCase":
                screen.scrollToRow("HIDDEN",failure); screen.listView.layout();
                expect(screen.layoutManager.last==6 && screen.refreshed==1 && unknown[0]==0); break;
            case "group":
                screen.scrollToRow("hidden",failure); screen.listView.layout();
                expect(screen.layoutManager.last==6 && screen.refreshed==1); break;
            case "hidingAliases":
                // The exact production row builder formerly put child aliases on the parent while collapsed.
                for (boolean premium : new boolean[]{false, true}) {
                    String[] keys = {"hideAccountsSection", "hidePremiumSection", "hideHelpSection"};
                    for (int i = 0; i < keys.length; i++) {
                        String key = keys[i];
                        String legacy = Character.toUpperCase(key.charAt(0)) + key.substring(1);
                        for (String request : new String[]{key, legacy, key.toUpperCase(Locale.ROOT)}) {
                            var hiding = new OpenExteraChatsActivity(premium);
                            hiding.create();
                            expect(!hiding.hideSettingsExpanded && hiding.hideAccountsSectionRow == -1);
                            hiding.scrollToRow(request, failure);
                            hiding.listView.layout();
                            int child = new int[]{hiding.hideAccountsSectionRow, hiding.hidePremiumSectionRow, hiding.hideHelpSectionRow}[i];
                            expect(hiding.hideSettingsExpanded && !hiding.hideAiExpanded && hiding.refreshed == 1);
                            expect(child == hiding.hideSettingsGroupRow + i + 1);
                            expect(hiding.layoutManager.last == child && hiding.listView.pending.getAsInt() == child);
                            expect(key.equals(hiding.rowMapReverse.get(child)) && unknown[0] == 0);
                        }
                    }
                    var parent = new OpenExteraChatsActivity(premium);
                    parent.create();
                    parent.scrollToRow("HIDESETTINGSSECTIONS", failure); parent.listView.layout();
                    expect(!parent.hideSettingsExpanded && !parent.hideAiExpanded && parent.refreshed == 0);
                    expect(parent.layoutManager.last == parent.hideSettingsGroupRow && unknown[0] == 0);
                    parent.scrollToRow("HIDEACTIONBARSTATUS", failure); parent.listView.layout();
                    expect(unknown[0] == (premium ? 0 : 1));
                    if (premium) expect(parent.layoutManager.last == parent.hideActionBarStatusRow);
                    unknown[0] = 0;
                }
                break;
            case "transition":
                screen.inTransitionAnimation = true;
                screen.scrollToRow("inputPlate",failure); screen.listView.layout();
                expect(screen.layoutManager.last==-1);
                screen.onTransitionAnimationEnd(true,false); screen.listView.layout();
                expect(screen.layoutManager.last==2 && screen.listView.pending.getAsInt()==2 && unknown[0]==0); break;
            case "account":
                screen.scrollToRow("inputPlate",failure);
                screen.userConfig.session=new UserConfig.AccountSession();
                screen.listView.layout();
                expect(screen.layoutManager.last==-1&&unknown[0]==0);break;
            case "pause":
                screen.scrollToRow("inputPlate",failure);
                screen.onPause();screen.listView.layout();
                expect(screen.layoutManager.last==-1&&unknown[0]==0);break;
            case "latest":
                screen.scrollToRow("gone",failure); screen.scrollToRow("inputPlate",failure); screen.listView.layout();
                expect(unknown[0]==0 && screen.layoutManager.last==2); break;
        }
    }
}
