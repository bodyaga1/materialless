"""Run production FAQ/search callbacks against a deterministic UI/network queue and view lifecycle."""
from pathlib import Path
import json
import xml.etree.ElementTree as ET
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
SETTINGS = ROOT / "SettingsActivity.java"
PROFILE = ROOT / "ProfileActivity.java"


def test_real_settings_binding_and_disposal_entrypoints():
    src = SETTINGS.read_text()
    profile = PROFILE.read_text()
    create = java_block(src, "public View createView(Context context)")
    assert create.index("fragmentView = contentView") < create.index("searchBoundAdapter = listView.adapter") < create.index("if (searchOnly) {", create.index("searchBoundAdapter = listView.adapter"))
    assert "search.loadFaqWebPage()" not in create
    expand = java_block(create, "public void onSearchExpand()")
    assert "settingsSearchOpen = true" in expand and "loadSettingsFaqOnDemand(search, viewGeneration)" in expand
    assert "settingsSearchOpen = false" in java_block(create, "public void onSearchCollapse()")
    assert "notifySettingsSearchChanged(this, viewGeneration)" in create
    for signature in ("public void clearViews()", "public void onFragmentDestroy()", "public View createView(Context context)"):
        assert "disposeSettingsSearchView()" in java_block(src, signature)
    for signature in ("public void clearViews()", "public void onFragmentDestroy()", "public View createView(Context context)"):
        assert "searchAdapter.dispose()" in java_block(profile, signature)


@pytest.mark.skipif(not shutil.which("javac"), reason="requires JDK")
@pytest.mark.parametrize("scenario", ["lifecycle", "normalized_search", "blank_query",
                                     "unicode_separators", "unicode_blank"])
def test_production_faq_load_and_search_lifecycle(tmp_path, scenario):
    src = SETTINGS.read_text()
    profile = PROFILE.read_text()
    settings_methods = "\n".join(java_block(src, signature) for signature in (
        "private void disposeSettingsSearchView()", "private boolean isCurrentSettingsSearch(",
        "private boolean isSettingsSearchViewBound(", "private void notifySettingsSearchChanged(",
        "private void loadSettingsFaqOnDemand(",
    ))
    adapter = profile[profile.index("    public static class SearchAdapter extends"): ]
    start = adapter.index("        private SearchResult[] searchArray;")
    end = adapter.index("        private void ensureSearchArray()", start)
    methods = adapter[start:end]
    methods += "\n" + "\n".join(java_block(adapter, signature) for signature in (
        "public void loadFaqWebPage()", "private void finishFaqLoad(", "private void applyFaqSnapshot(",
        "public void search(String text)", "private static boolean isSearchResultAvailable(",
    ))
    harness = """
    import java.util.*;
    class FaqLifecycleProbe {
        static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);}
        static class Context {}
        static class DictationAsr {static boolean available,downloaded;static boolean isLocalTranscriptionAvailable(int account){return available;}static boolean anyDownloaded(){return downloaded;}}
        static class View {}
        static class BaseFragment {
            boolean isFinished,paused,finishing;
            boolean isFinishing(){return finishing;}
            int account=0;
            View fragmentView;
            int getCurrentAccount(){return account;}
            boolean isPaused(){return paused;}
            int getThemedColor(int c){return c;}
        }
        static class UserConfig {
            static class AccountSession {final long userId;AccountSession(long id){userId=id;}}
            AccountSession session = new AccountSession(100);
            static UserConfig[] items={new UserConfig(), new UserConfig(),new UserConfig(),new UserConfig()};
            static final int MAX_ACCOUNT_COUNT=4;
            static UserConfig getInstance(int a){return items[a];}
            AccountSession getAccountSession(){return session;}
            boolean matchesAccountSession(AccountSession expected){return expected==session&&session.userId>0;}
            long getClientUserId(){return session.userId;}
            boolean isClientActivated(){return session.userId>0;}
        }
        static class TLObject {}
        static class TLRPC {
            static class TL_messages_getWebPage extends TLObject {String url;int hash;}
            static class WebPage extends TLObject {CachedPage cached_page=new CachedPage();}
            static class CachedPage {ArrayList<TL_iv.PageBlock> blocks=new ArrayList<>();}
            static class TL_messages_webPage extends TLObject {
                ArrayList<Object> users=new ArrayList<>(),chats=new ArrayList<>();
                WebPage webpage;
            }
        }
        static class TL_iv {
            static class PageBlock {}
            static class pageBlockParagraph extends PageBlock {String text;}
            static class pageBlockList extends PageBlock {ArrayList<PageListItem> items=new ArrayList<>();}
            static class pageBlockAnchor extends PageBlock {}
            static class PageListItem {}
            static class TL_pageListItemText extends PageListItem {String text;}
        }
        static class ArticleViewer {
            static String getUrl(String text){return "https://example.invalid/"+text;}
            static CharSequence getPlainText(String text){return text;}
        }
        static class MessagesController {
            static class FaqSearchResult {
                final String title;final String[] path;final String url;
                FaqSearchResult(String t,String[] p,String u){title=t;path=p;url=u;}
            }
            ArrayList<FaqSearchResult> faqSearchArray=new ArrayList<>();
            TLRPC.WebPage faqWebPage;
            int entityUpdates;
            void putUsers(ArrayList<Object> users,boolean cache){entityUpdates++;}
            void putChats(ArrayList<Object> chats,boolean cache){entityUpdates++;}
            static MessagesController[] items={new MessagesController(),new MessagesController(),new MessagesController(),new MessagesController()};
            static MessagesController getInstance(int account){return items[account];}
        }
        interface Response {void run(TLObject response,TLObject error);}
        static class ConnectionsManager {
            static ArrayList<Response> replies=new ArrayList<>();
            static ConnectionsManager getInstance(int account){return new ConnectionsManager();}
            void sendRequest(TLObject req, Response reply){replies.add(reply);}
            static void reply(int index,TLObject response){replies.remove(index).run(response,null);}
        }
        static class AndroidUtilities {
            static ArrayList<Runnable> ui = new ArrayList<>();
            static void runOnUIThread(Runnable r){ui.add(r);}
            static void flush(){while(!ui.isEmpty())ui.remove(0).run();}
        }
        static class Utilities {
            static class SearchQueue {
                final ArrayList<Runnable> work=new ArrayList<>();
                void cancelRunnable(Runnable r){work.remove(r);}
                void postRunnable(Runnable r,long delay){work.add(r);}
                void run(){while(!work.isEmpty())work.remove(0).run();}
            }
            static SearchQueue searchQueue=new SearchQueue();
        }
        static class TextUtils {static boolean isEmpty(CharSequence c){return c==null||c.length()==0;}}
        static class R {static class string {static int TelegramFaqUrl=1,SettingsSearchFaq=2,SettingsNoRecent=3,SettingsNoResults=4;}}
        static class LocaleController {
            static String getString(int n){return "faq";}
            static LocaleController getInstance(){return new LocaleController();}
            String getTranslitString(String s){
                if(s.equals("ёж"))return "yozh";
                return s;
            }
        }
        static String getString(int n){return LocaleController.getString(n);}
        static class Theme {static int key_windowBackgroundWhiteBlueText4=1;}
        static class FileLog {static void e(Exception e){throw new AssertionError(e);}}
        static class ForegroundColorSpan {ForegroundColorSpan(int c){}}
        static class Spanned {static int SPAN_EXCLUSIVE_EXCLUSIVE=0;}
        static class SpannableStringBuilder implements CharSequence {
            final String value;
            final List<String> spans=new ArrayList<>();
            SpannableStringBuilder(String v){value=v;}
            void setSpan(Object span,int start,int end,int flag){
                check(start>=0&&end<=value.length()&&start<end,"out-of-range highlight");
                spans.add(value.substring(start,end));
            }
            public String toString(){return value;}
            public int length(){return value.length();}
            public char charAt(int index){return value.charAt(index);}
            public CharSequence subSequence(int start,int end){return value.substring(start,end);}
        }
        static class UniversalAdapter {
            int updates;
            void update(boolean animate){updates++;}
        }
        static class UniversalRecyclerView extends View {UniversalAdapter adapter=new UniversalAdapter();}
        static class ProfileActivity extends BaseFragment {
            SearchAdapter searchAdapter;
            static class Empty {Sticker stickerView=new Sticker();Title title=new Title();}
            static class Sticker {Sticker getImageReceiver(){return this;}void startAnimation(){}}
            static class Title {void setText(String s){}}
            Empty emptyView=new Empty();
            static class SearchAdapter {
                static class SearchResult {String searchTitle;int guid;SearchResult(String s){searchTitle=s;}SearchResult(String s,int g){searchTitle=s;guid=g;}}
                void ensureSearchArray(){if(searchArray==null)searchArray=new SearchResult[]{new SearchResult("Downloads"),new SearchResult("Chats"),new SearchResult("Local transcription",1006)};}
                void notifyDataSetChanged(){}
                // SEARCH_ADAPTER
            }
        }
        static class SettingsActivity extends BaseFragment {
            ProfileActivity.SearchAdapter search;
            UniversalRecyclerView listView;
            long searchViewGeneration;
            View searchBoundRoot;
            UniversalRecyclerView searchBoundList;
            UniversalAdapter searchBoundAdapter;
            boolean pendingItemsUpdate,pendingItemsUpdateAnimated,settingsSearchOpen,settingsContentReady;
            float settingsIdentityProgress; Object settingsIdentityNotch;
            void dismissAccountsMenu(){}
            void clearSettingsIdentityTitle(){}
            // SETTINGS_METHODS
            void beginView() {
                disposeSettingsSearchView();
                long generation=searchViewGeneration;
                search=new ProfileActivity.SearchAdapter(this,new Context()) {
                    @Override public void notifyDataSetChanged(){notifySettingsSearchChanged(this,generation);}
                };
            }
            void bindView() {
                fragmentView=searchBoundRoot=new View();
                listView=searchBoundList=new UniversalRecyclerView();
                searchBoundAdapter=listView.adapter;
            }
            void openSearch() {
                settingsSearchOpen=true;
                loadSettingsFaqOnDemand(search,searchViewGeneration);
                AndroidUtilities.flush();
            }
            void closeSearch(){settingsSearchOpen=false;}
            void clearView() {disposeSettingsSearchView();listView=null;fragmentView=null;}
            void resumeView() {paused=false;if(pendingItemsUpdate&&listView!=null){listView.adapter.update(pendingItemsUpdateAnimated);pendingItemsUpdate=false;}}
        }
        static TLRPC.TL_messages_webPage page(String title) {
            var response = new TLRPC.TL_messages_webPage();
            response.webpage = new TLRPC.WebPage();
            var list=new TL_iv.pageBlockList();
            var item=new TL_iv.TL_pageListItemText();item.text=title;list.items.add(item);
            response.webpage.cached_page.blocks.add(list);
            return response;
        }
        static void reset() {
            ConnectionsManager.replies.clear();AndroidUtilities.ui.clear();Utilities.searchQueue.work.clear();
            for(int i=0;i<4;i++){MessagesController.items[i]=new MessagesController();UserConfig.items[i]=new UserConfig();}
        }
        static void checkNormalizedSearch(boolean unicodeSeparators){
            reset();
            var screen=new SettingsActivity();screen.beginView();screen.bindView();screen.openSearch();
            String title=/* RUSSIAN_GIFS_TITLE */; // actual localized search label
            String faqTitle="Сохранённые GIF: помощь";
            screen.search.searchArray=new ProfileActivity.SearchAdapter.SearchResult[]{
                new ProfileActivity.SearchAdapter.SearchResult(title),
                new ProfileActivity.SearchAdapter.SearchResult("Yozh option"),
                new ProfileActivity.SearchAdapter.SearchResult("Other")
            };
            ConnectionsManager.reply(0,page(faqTitle));AndroidUtilities.flush();
            // The common spelling with е must match a title that uses ё.
            screen.search.search("сохраненные gif");Utilities.searchQueue.run();AndroidUtilities.flush();
            check(screen.search.searchResults.size()==1&&screen.search.faqSearchResults.size()==1,
                "ordinary search missed actual Russian label/FAQ without ё");
            check(screen.search.searchResults.get(0).searchTitle.equals(title),"wrong setting opened");
            check(screen.search.resultNames.get(0).toString().equals(title)&&screen.search.resultNames.get(1).toString().equals(faqTitle),
                "normalization changed original displayed titles");
            for(CharSequence name:screen.search.resultNames){
                var spans=((SpannableStringBuilder)name).spans;
                check(spans.equals(List.of("Сохранённые","GIF")),"highlight no longer matches original spelling: "+spans);
            }
            // Copied text with common whitespace and uppercase Ё behaves identically.
            screen.search.search("  СОХРАНЁННЫЕ\\t  GIF  ");Utilities.searchQueue.run();AndroidUtilities.flush();
            check(screen.search.searchResults.size()==1&&screen.search.faqSearchResults.size()==1,
                "tabs or repeated whitespace split query incorrectly");
            if(unicodeSeparators){
                for(String separator:List.of("\u00a0","\u202f","\u2003")){
                    screen.search.search(separator+"СОХРАНЁННЫЕ"+separator+"GIF"+separator);
                    Utilities.searchQueue.run();AndroidUtilities.flush();
                    check(screen.search.searchResults.size()==1&&screen.search.faqSearchResults.size()==1,
                        "copied Unicode space inside query did not separate the words");
                    check(screen.search.resultNames.get(0).toString().equals(title)
                        &&screen.search.resultNames.get(1).toString().equals(faqTitle),"space normalization changed title");
                    for(CharSequence name:screen.search.resultNames)
                        check(((SpannableStringBuilder)name).spans.equals(List.of("Сохранённые","GIF")),"Unicode-space highlight changed");
                }
            }
            // Direct normalization must NOT discard the existing ё -> yo transliteration fallback.
            screen.search.search("ЁЖ");Utilities.searchQueue.run();AndroidUtilities.flush();
            check(screen.search.searchResults.size()==1&&screen.search.searchResults.get(0).searchTitle.equals("Yozh option"),
                "existing transliteration fallback changed");
        }
        static void checkBlankQuery(boolean unicodeSeparators){
            reset();
            var screen=new SettingsActivity();screen.beginView();screen.bindView();screen.openSearch();
            screen.search.search("Chats");Utilities.searchQueue.run();AndroidUtilities.flush();
            check(screen.search.searchWas,"ordinary query not visible");
            screen.search.search("Downloads");Utilities.searchQueue.run(); // old query queued on UI
            int updates=screen.listView.adapter.updates;
            screen.search.search(unicodeSeparators ? "\u00a0\u202f\u2003" : " \\t \\n ");
            check(!screen.search.searchWas&&screen.search.searchResults.isEmpty()&&screen.search.faqSearchResults.isEmpty(),
                "whitespace-only query did not immediately restore recents");
            check(Utilities.searchQueue.work.isEmpty(),"blank query unnecessarily started debounce");
            AndroidUtilities.flush();
            check(screen.listView.adapter.updates==updates+1&&!screen.search.searchWas,"old queued result restored search after whitespace clear");
            ConnectionsManager.reply(0,page("Downloads help"));AndroidUtilities.flush();
            check(Utilities.searchQueue.work.isEmpty()&&!screen.search.searchWas&&screen.search.faqSearchArray.size()==1,
                "late FAQ restarted a whitespace-only search");
        }
        public static void main(String[] args) {
            if(args[0].equals("normalized_search")){checkNormalizedSearch(false);return;}
            if(args[0].equals("blank_query")){checkBlankQuery(false);return;}
            if(args[0].equals("unicode_separators")){checkNormalizedSearch(true);return;}
            if(args[0].equals("unicode_blank")){checkBlankQuery(true);return;}
            reset();
            var screen=new SettingsActivity();
            screen.beginView();
            screen.search.notifyDataSetChanged();
            check(!screen.pendingItemsUpdate,"unbound ordinary settings never queues FAQ update");
            screen.bindView();
            check(ConnectionsManager.replies.isEmpty(),"creating settings must not start FAQ");
            screen.openSearch();
            check(ConnectionsManager.replies.size()==1,"FAQ requested only when search opens");
            var list=screen.listView;
            ConnectionsManager.reply(0,page("Downloads help"));AndroidUtilities.flush();
            check(list.adapter.updates==1&&screen.search.faqSearchArray.size()==1,"valid FAQ result rendered");
            screen.search.loadFaqWebPage();check(screen.search.faqSearchArray.size()==1,"no duplicate FAQ");
            reset();screen=new SettingsActivity();screen.beginView();screen.bindView();screen.openSearch();
            screen.paused=true;ConnectionsManager.reply(0,page("Downloads public"));AndroidUtilities.flush();
            check(screen.listView.adapter.updates==0&&screen.pendingItemsUpdate,"valid paused callback deferred");
            screen.resumeView();check(screen.listView.adapter.updates==1,"deferred callback rendered on resume");
            reset();screen=new SettingsActivity();screen.beginView();screen.bindView();screen.openSearch();list=screen.listView;
            var old=screen.search;screen.clearView();
            ConnectionsManager.reply(0,page("Downloads cached"));AndroidUtilities.flush();
            check(list.adapter.updates==0&&MessagesController.getInstance(0).faqWebPage!=null,"abandoned view never notified, valid FAQ cached");
            screen.beginView();screen.bindView();
            check(screen.listView.adapter.updates==0&&screen.search.faqSearchArray.isEmpty()&&!screen.pendingItemsUpdate,"cached FAQ cannot redraw first settings page");
            screen.openSearch();
            check(screen.listView.adapter.updates==1&&screen.search.faqSearchArray.size()==1,"reopened search receives cached data");
            old.notifyDataSetChanged();check(screen.listView.adapter.updates==1,"old source cannot notify new list");
            reset();screen=new SettingsActivity();screen.beginView();screen.bindView();screen.openSearch();old=screen.search;list=screen.listView;
            screen.beginView();screen.bindView();screen.openSearch();
            ConnectionsManager.reply(0,page("First request"));AndroidUtilities.flush();
            check(screen.listView.adapter.updates==0&&list.adapter.updates==0,"old in-flight result cannot update either replaced view");
            ConnectionsManager.reply(0,page("Second request"));AndroidUtilities.flush();
            check(screen.listView.adapter.updates==1&&screen.search.faqSearchArray.size()==1,"current in-flight result uses first confirmed cache");
            reset();screen=new SettingsActivity();screen.beginView();screen.bindView();screen.openSearch();
            UserConfig.getInstance(0).session=new UserConfig.AccountSession(200);
            ConnectionsManager.reply(0,page("Stale session"));AndroidUtilities.flush();
            check(screen.listView.adapter.updates==0&&MessagesController.getInstance(0).faqWebPage==null&&MessagesController.getInstance(0).entityUpdates==0,
                "same account slot new authorization cannot consume stale response");
            reset();screen=new SettingsActivity();screen.beginView();screen.bindView();screen.openSearch();
            screen.search.search("Local transcription");Utilities.searchQueue.run();AndroidUtilities.flush();
            check(screen.search.searchResults.isEmpty(),"unavailable local model is hidden");
            DictationAsr.available=true;
            screen.search.search("Local transcription ");Utilities.searchQueue.run();AndroidUtilities.flush();
            check(screen.search.searchResults.isEmpty(),"missing download is hidden");
            DictationAsr.downloaded=true;
            screen.search.search("Local");Utilities.searchQueue.run();AndroidUtilities.flush();
            check(screen.search.searchResults.size()==1,"downloaded local model is visible");
            DictationAsr.available=DictationAsr.downloaded=false;
            screen.search.search("Downloads");Utilities.searchQueue.run();AndroidUtilities.flush();
            check(screen.search.searchResults.size()==1&&screen.search.faqSearchResults.isEmpty(),"query initially matches settings");
            ConnectionsManager.reply(0,page("Downloads help"));AndroidUtilities.flush();Utilities.searchQueue.run();AndroidUtilities.flush();
            check(screen.search.faqSearchResults.size()==1,"active query rerun when valid FAQ arrives");
            screen.search.search("Downloads");Utilities.searchQueue.run(); // old result queued on UI
            screen.search.search("Chats");Utilities.searchQueue.run();
            screen.search.search("Downloads"); // same text as first but newer generation
            int updates=screen.listView.adapter.updates;
            AndroidUtilities.flush();
            check(screen.listView.adapter.updates==updates,"stale A→B→A results discarded");
            Utilities.searchQueue.run();AndroidUtilities.flush();
            check(screen.search.searchResults.size()==1&&screen.listView.adapter.updates==updates+1,"latest result rendered exactly once");
            reset();screen=new SettingsActivity();screen.beginView();screen.bindView();screen.openSearch();
            list=screen.listView;screen.listView=new UniversalRecyclerView();
            ConnectionsManager.reply(0,page("Replaced unbound list"));AndroidUtilities.flush();
            check(list.adapter.updates==0&&screen.listView.adapter.updates==0,"identity mismatch never updates wrong list");
            reset();screen=new SettingsActivity();screen.beginView();screen.bindView();screen.openSearch();
            screen.finishing=true;ConnectionsManager.reply(0,page("Closing view"));AndroidUtilities.flush();
            check(screen.listView.adapter.updates==0,"closing settings never receives late UI update");
            reset();screen=new SettingsActivity();screen.beginView();screen.bindView();screen.openSearch();
            ConnectionsManager.reply(0,null);AndroidUtilities.flush();
            check(screen.listView.adapter.updates==0&&!screen.search.loadingFaqPage,"failed request clears loading flag");
            screen.search.loadFaqWebPage();check(ConnectionsManager.replies.size()==1,"retry possible");
            reset();screen=new SettingsActivity();screen.beginView();screen.bindView();screen.openSearch();
            screen.closeSearch();
            ConnectionsManager.reply(0,page("Closed search"));AndroidUtilities.flush();
            check(screen.listView.adapter.updates==0&&!screen.pendingItemsUpdate,"late FAQ cannot redraw ordinary settings");
            reset();screen=new SettingsActivity();screen.beginView();screen.bindView();
            screen.settingsSearchOpen=true;screen.loadSettingsFaqOnDemand(screen.search,screen.searchViewGeneration);
            screen.clearView();AndroidUtilities.flush();
            check(ConnectionsManager.replies.isEmpty(),"queued demand cannot load after view removal");
        }
    }
    """
    probe = tmp_path / "FaqLifecycleProbe.java"
    resources = ROOT.parents[3] / "res/values-ru-rRU/strings_oe_chats.xml"
    gif_title = ET.parse(resources).find("./string[@name='OEChatsSearchUnlimitedGifs']").text
    probe.write_text(harness.replace("// SEARCH_ADAPTER", methods).replace("// SETTINGS_METHODS", settings_methods)
                     .replace("/* RUSSIAN_GIFS_TITLE */", json.dumps(gif_title, ensure_ascii=False)))
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "FaqLifecycleProbe", scenario], check=True)
