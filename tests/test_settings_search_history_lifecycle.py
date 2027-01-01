"""Exercise the bound settings-search click, confirmation and recent history methods."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"


def methods_for(source):
    methods = java_block(source, "public void addRecent(Object object)")
    methods += "\n" + java_block(source, "public void clearRecent()")
    if "private void onSettingsSearchResultClick(" in source:
        outer = "\n".join(java_block(source, signature) for signature in (
            "private boolean isSettingsSearchListCurrent(", "private void onSettingsSearchResultClick(",
            "private boolean onSettingsSearchResultLongClick(",
        ))
    else:
        # Execute the old inline listener bodies with the same bound source/list arguments.
        outer = ""
        for listener, name, return_type in (
            ("setOnItemClickListener", "onSettingsSearchResultClick", "void"),
            ("setOnItemLongClickListener", "onSettingsSearchResultLongClick", "boolean"),
        ):
            signature = "searchListView." + listener + "((view, position) -> {"
            start = source.index(signature) + len(signature)
            end = source.index("\n            });", start)
            outer += f"private {return_type} {name}(SearchAdapter source, RecyclerListView owner, int position) {{\n" + source[start:end] + "\n}\n"
    return methods, outer


def modern_branch(source):
    start = source.index("} else if (item.instanceOf(SettingsSearchCell.Factory.class)) {")
    end = source.index("\n        switch (item.id)", start)
    branch = source[start:end].replace("ProfileActivity.SearchAdapter", "SearchAdapter")
    return "void click(UItem item) {\n" + branch.replace("} else if", "if", 1) + "\n}"


@unittest.skipUnless(shutil.which("java"), "JDK required")
class SettingsSearchHistoryLifecycle(unittest.TestCase):
    def run_scenario(self, scenario):
        profile = (JAVA / "ProfileActivity.java").read_text()
        settings = (JAVA / "SettingsActivity.java").read_text()
        methods, outer = methods_for(profile)
        harness = r'''
import java.util.*;
class HistoryProbe {
    static void expect(boolean v,String m){if(!v)throw new AssertionError(m);}
    static class Activity {}
    static class Layout {}
    static class RecyclerListView {}
    static class SettingsSearchCell {static class Factory {}}
    static class UItem {Object object;UItem(Object value){object=value;}boolean instanceOf(Class<?> type){return true;}}
    static class R {static class string {static final int ClearSearchAlertTitle=1,ClearSearchAlert=2,ClearButton=3,Cancel=4;}}
    static class LocaleController {static String getString(int n){return "text"+n;}}
    static class Theme {static int key_text_RedBold=1;}
    static class ThemeBind {static void textColor(TextView v,int c){}}
    static class TextView {}
    static class DialogInterface {static final int BUTTON_POSITIVE=1;}
    static class AlertDialog {
        static final int BUTTON_POSITIVE=1;
        TextView getButton(int n){return null;}
        Runnable confirm;
        interface Action {void click(Object dialog,int which);}
        static class Builder {
            AlertDialog dialog=new AlertDialog();Builder(Activity a,Object provider){}
            Builder setTitle(String s){return this;}Builder setMessage(String s){return this;}
            Builder setPositiveButton(String s,Action action){dialog.confirm=()->action.click(dialog,0);return this;}
            Builder setNegativeButton(String s,Action action){return this;}AlertDialog create(){return dialog;}
        }
    }
    static class MessagesController {
        static class FaqSearchResult {
            int num;String url="example.invalid";
            @Override public String toString(){return "faq:"+num;}
        }
        static final Prefs prefs=new Prefs();static Prefs getGlobalMainSettings(){return prefs;}
    }
    static class NotificationCenter {
        static final int openArticle=1;static int opened;
        static NotificationCenter getInstance(int a){return new NotificationCenter();}
        void postNotificationName(int id,Object page,String url){opened++;}
    }
    static class Prefs {
        int writes;Set<String> values=new HashSet<>();
        Prefs edit(){return this;}
        Prefs putStringSet(String key,Set<String> set){values=new HashSet<>(set);return this;}
        Prefs remove(String key){values.clear();return this;}
        boolean commit(){writes++;return true;}
    }
    static class SearchAdapter {
        static class SearchResult {
            final int guid;int num,opened,historyWritesOnOpen=-1;
            SearchResult(int guid){this.guid=guid;}
            @Override public boolean equals(Object o){return o instanceof SearchResult r && r.guid==guid;}
            @Override public String toString(){return num+":1:"+guid;}
            void open(Layout layout){opened++;historyWritesOnOpen=MessagesController.prefs.writes;}
        }
        final ArrayList<Object> recentSearches=new ArrayList<>();
        final ArrayList<SearchResult> searchResults=new ArrayList<>();
        final ArrayList<MessagesController.FaqSearchResult> faqSearchArray=new ArrayList<>(),faqSearchResults=new ArrayList<>();
        boolean searchWas,disposed,sessionCurrent=true;Object faqWebPage;
        int notified,maxNotifiedSize;
        boolean isCurrentOwner(){return !disposed&&sessionCurrent;}
        boolean isSearchWas(){return searchWas;}
        void notifyDataSetChanged(){notified++;maxNotifiedSize=Math.max(maxNotifiedSize,recentSearches.size());}
        // HISTORY
    }
    SearchAdapter searchAdapter=new SearchAdapter(),search=searchAdapter;
    RecyclerListView searchListView=new RecyclerListView();
    boolean finishing,paused;
    int currentAccount=0,numberRow=42;
    Object resourcesProvider;
    AlertDialog shown;
    Layout layout=new Layout();Activity activity=new Activity();
    boolean isFinishing(){return finishing;}boolean isPaused(){return paused;}
    Layout getParentLayout(){return layout;}Activity getParentActivity(){return activity;}
    void showDialog(AlertDialog dialog){shown=dialog;}
    long searchViewGeneration=17;
    boolean isSettingsSearchViewBound(SearchAdapter source,long generation){return source==search&&source.isCurrentOwner()&&generation==searchViewGeneration;}
    // OUTER
    // MODERN
    public static void main(String[] args){
        var f=new HistoryProbe();var old=f.searchAdapter;var list=f.searchListView;var result=new SearchAdapter.SearchResult(1);
        switch(args[0]){
        case "disposed":
            old.disposed=true;old.addRecent(result);old.disposed=false;old.sessionCurrent=false;old.addRecent(result);
            expect(MessagesController.prefs.writes==0&&old.recentSearches.isEmpty(),"retired or replaced account adapter wrote history");break;
        case "invalid":
            old.addRecent(42);expect(MessagesController.prefs.writes==0&&old.recentSearches.isEmpty(),"non-result entered history");old.addRecent(null);expect(MessagesController.prefs.writes==0&&old.recentSearches.isEmpty(),"null entered history");break;
        case "bounded":
            for(int i=1;i<=21;i++)old.addRecent(new SearchAdapter.SearchResult(i));
            expect(old.recentSearches.size()==20&&old.maxNotifiedSize==20&&MessagesController.prefs.values.size()==20,"adapter notified an oversized recent list");
            old.addRecent(new SearchAdapter.SearchResult(20));expect(old.recentSearches.size()==20&&((SearchAdapter.SearchResult)old.recentSearches.get(0)).guid==20,"ordinary recents dedup changed");break;
        case "stale-list":
            old.disposed=true;f.searchAdapter=new SearchAdapter();f.searchListView=new RecyclerListView();f.searchAdapter.searchWas=true;f.searchAdapter.searchResults.add(result);
            f.onSettingsSearchResultClick(old,list,0);expect(result.opened==0&&MessagesController.prefs.writes==0,"old search list opened a row of the rebuilt screen");
            f.paused=true;f.onSettingsSearchResultClick(f.searchAdapter,f.searchListView,0);expect(result.opened==0,"covered screen opened a queued result");break;
        case "header":
            old.recentSearches.add(result);f.onSettingsSearchResultClick(old,list,0);
            expect(MessagesController.prefs.writes==0&&old.recentSearches.size()==1&&result.opened==0,"header inserted a non-result into recents");break;
        case "legacy-order":
            old.searchWas=true;old.searchResults.add(result);f.onSettingsSearchResultClick(old,list,0);
            expect(result.opened==1&&result.historyWritesOnOpen==1&&MessagesController.prefs.values.contains("0:1:1"),"valid result history must be committed before navigation can dispose the source");
            var faq=new MessagesController.FaqSearchResult();old.searchWas=false;old.recentSearches.clear();old.faqSearchArray.add(faq);
            int before=MessagesController.prefs.writes;f.onSettingsSearchResultClick(old,list,1);
            expect(NotificationCenter.opened==1&&MessagesController.prefs.writes==before,"default FAQ result changed existing non-recent behavior");break;
        case "clear-confirm":
            old.recentSearches.add(result);expect(f.onSettingsSearchResultLongClick(old,list,1),"real history clear dialog not shown");
            old.disposed=true;f.searchAdapter=new SearchAdapter();f.searchAdapter.recentSearches.add(result);f.searchListView=new RecyclerListView();
            f.shown.confirm.run();expect(f.searchAdapter.recentSearches.size()==1&&MessagesController.prefs.writes==0,"old clear confirmation erased newer list history");
            expect(f.onSettingsSearchResultLongClick(f.searchAdapter,f.searchListView,1),"bound clear confirmation not shown");f.shown.confirm.run();
            expect(f.searchAdapter.recentSearches.isEmpty()&&MessagesController.prefs.writes==1,"valid confirmed clear was suppressed");break;
        case "modern-order":
            f.click(new UItem(result));expect(result.opened==1&&result.historyWritesOnOpen==1,"modern settings navigation ran before saving recents");break;
        }
    }
}
'''
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "HistoryProbe.java"
            path.write_text(harness.replace("// HISTORY", methods).replace("// OUTER", outer)
                            .replace("// MODERN", modern_branch(settings)))
            result = subprocess.run(["java", str(path), scenario], text=True, capture_output=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_retired_or_replaced_session_cannot_save_recent(self):
        self.run_scenario("disposed")

    def test_only_real_search_results_are_accepted(self):
        self.run_scenario("invalid")

    def test_notify_never_exposes_over_limit_history(self):
        self.run_scenario("bounded")

    def test_stale_list_click_cannot_open_rebuilt_screen(self):
        self.run_scenario("stale-list")

    def test_invalid_header_is_never_recent(self):
        self.run_scenario("header")

    def test_legacy_valid_click_saves_before_navigation(self):
        self.run_scenario("legacy-order")

    def test_clear_confirmation_belongs_to_old_bound_list(self):
        self.run_scenario("clear-confirm")

    def test_modern_valid_click_saves_before_navigation(self):
        self.run_scenario("modern-order")

    def test_modern_list_callback_captures_current_view_generation(self):
        source = (JAVA / "SettingsActivity.java").read_text()
        create = java_block(source, "public View createView(Context context)")
        start = create.index("listView = new UniversalRecyclerView(")
        listener = create[start:create.index("@Override", start)]
        self.assertIn("isSettingsSearchViewBound(viewSearch, viewGeneration)", listener)
        self.assertIn("final ProfileActivity.SearchAdapter viewSearch = search;", create[:start])

    def test_history_wire_format_remains_legacy_compatible(self):
        source = (JAVA / "ProfileActivity.java").read_text()
        result = java_block(source, "public static class SearchResult {")
        writer = java_block(result, "public String toString()")
        self.assertIn("data.writeInt32(num);", writer)
        self.assertIn("data.writeInt32(1);", writer)
        self.assertIn("data.writeInt32(guid);", writer)
        reader = java_block(source, "private void updateSearchArray()")
        self.assertIn("resultHashMap.get(SettingsHelper.normalizeLegacySearchGuid(data.readInt32(false)))", reader)
        self.assertIn('getStringSet("settingsSearchRecent2", null)', reader)


if __name__ == "__main__":
    unittest.main()
