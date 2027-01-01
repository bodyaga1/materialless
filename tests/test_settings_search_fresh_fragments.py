"""Indexing settings must not retain an Android screen's lifecycle/configuration snapshot."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'


@pytest.mark.skipif(not shutil.which('javac'), reason='requires JDK')
def test_search_opens_a_new_screen_with_current_preferences(tmp_path):
    source = (JAVA / 'tw/nekomimi/nekogram/helpers/SettingsHelper.java').read_text()
    profile = (JAVA / 'org/telegram/ui/ProfileActivity.java').read_text()
    base = (JAVA / 'tw/nekomimi/nekogram/settings/BaseNekoSettingsActivity.java').read_text()
    assert 'SettingsHelper.onCreateSearchArray(currentAccount,' in profile
    assert 'SettingsHelper.onCreateSearchArray(getCurrentAccount(),' in base
    result_source = (JAVA / 'tw/nekomimi/nekogram/helpers/SettingsSearchResult.java').read_text()
    methods = source[source.index('    public interface Callback {'):
                     source.index('    private static final Pattern LOCAL_SETTINGS_LINK')]
    result = result_source[result_source.index('public class SettingsSearchResult'):].replace(
        'public class SettingsSearchResult', 'static class SettingsSearchResult', 1)
    screen_names = ('OpenExteraGeneralActivity OpenExteraAppearanceActivity OpenExteraOtherActivity '
                    'OpenExteraAyuMomentsActivity AiSettingsActivity '
                    'MessageMotionSettingsActivity QuickStickersSettingsActivity InAppNotificationsSettingsActivity '
                    'OpenExteraCloudActivity NekoEmojiSettingsActivity').split()
    stubs = '\n'.join('static class ' + name + ' extends BaseNekoSettingsActivity {}' for name in screen_names)
    harness = r'''
import java.util.*;
import java.util.function.*;
class SettingsSearchFreshProbe {
    static int provider, presentationCount;
    static ArrayList<BaseFragment> presented = new ArrayList<>();
    static void expect(boolean yes, String message) { if (!yes) throw new AssertionError(message); }
    static class UserConfig {static int selectedAccount=9;}
    static class BaseFragment {
        final int preferenceAtConstruction = provider;
        int account=UserConfig.selectedAccount;
        int getCurrentAccount(){return account;}
        void setCurrentAccount(int a){account=a;}
        boolean finished;
        String scrolled;
        void resetFragment(){finished=false;}
        void scrollToRow(String key, Runnable unknown){if(!finished) scrolled=key;}
    }
    static class BaseNekoSettingsActivity extends BaseFragment {
        String getSearchTitle(){return getClass().getSimpleName();}
        int getSearchGuid(){return 25000;}
        int getSearchIcon(){return 12;}
        void buildRowsForSearch(){}
        HashMap<Integer,String> getSearchRows(){return new HashMap<>(Map.of(1,"target"));}
    }
    static class BaseNekoXSettingsActivity extends BaseFragment {
        int getBaseGuid(){return 13000;}
        int getDrawable(){return 12;}
        String getTitle(){return "Translator";}
        HashMap<Integer,String> getRowMapReverse(){return new HashMap<>(Map.of(1,"target"));}
    }
    static class OpenExteraChatsActivity extends BaseNekoSettingsActivity {
        static final int SCREEN_CHATS=0,SCREEN_MENUS=1,SCREEN_MEDIA=2,SCREEN_HIDING=3;
        final int screen;
        OpenExteraChatsActivity(){this(0);}
        OpenExteraChatsActivity(int screen){this.screen=screen;}
        @Override String getSearchTitle(){return "Chats" + screen;}
    }
    static class MateriallessSettingsActivity extends BaseNekoSettingsActivity {
        static final int PAGE_INTERFACE=1,PAGE_CHATS=2,PAGE_NOTIFICATIONS=3,PAGE_LOCAL_PREMIUM=4;
        final int page;
        MateriallessSettingsActivity(){this(0);}
        MateriallessSettingsActivity(int page){this.page=page;}
        @Override String getSearchTitle(){return "Materialless"+page;}
        @Override int getSearchGuid(){return page==0?29500:32000+page*100;}
        @Override HashMap<Integer,String> getSearchRows(){
            return page==PAGE_INTERFACE?new HashMap<>(Map.of(provider==1?22:21,"headerSurface")):super.getSearchRows();
        }
    }
    static class PillStackSettingsActivity extends BaseNekoSettingsActivity {
        @Override HashMap<Integer,String> getSearchRows(){return new HashMap<>(Map.of(0,"infiniteScrolling",2,"activePills",4+provider,"hiddenPills"));}
    }
    static class OpenExteraGlyphActivity extends BaseNekoSettingsActivity {
        @Override HashMap<Integer,String> getSearchRows(){return new HashMap<>(Map.of(1,"OEGlyphEnabled",2,"OEGlyphNewMessage",3,"OEGlyphCalls"));}
    }
    static class NekoTranslatorSettingsActivity extends BaseNekoXSettingsActivity {}
    static class MateriallessUpdateActivity extends BaseFragment {}
    static class MateriallessAboutActivity extends BaseFragment {}
    static class OpenExteraAppNavigationActivity extends BaseFragment {}
    static class FloatingDockSettingsActivity extends BaseFragment {
        static final int PAGE_MAIN=0,PAGE_LABELS=1;
        FloatingDockSettingsActivity(int page){}
        void addSearchResults(ArrayList<SettingsSearchResult> a,Callback c){}
    }
    static class MaterialSettingsListActivity extends BaseFragment {
        static int indexedAccount;
        MaterialSettingsListActivity(){}
        MaterialSettingsListActivity(int account){setCurrentAccount(account);}
        void addSearchResults(ArrayList<SettingsSearchResult> a,Callback c){indexedAccount=getCurrentAccount();}
    }
    static class AndroidUtilities {
        static final ArrayList<Runnable> queue=new ArrayList<>();
        static void runOnUIThread(Runnable r){queue.add(r);}
        static void flush(){while(!queue.isEmpty())queue.remove(0).run();}
    }
    static class R {
        static class string {static int OpenExtera=1, OEAppearanceTitle=2, OEAppearanceUseSystemEmoji=3,EmojiSets=4,Language=5,OpenExteraChats=6,
            OEChatsSearchReplyColors=7,OEChatsSearchReplyEmoji=8,OEChatsSearchReplyBackground=9,
            OEChatsSearchUnlimitedStickers=10,OEChatsSearchUnlimitedGifs=11,OEChatsSearchQuickTransitionChannels=12,OEChatsSearchQuickTransitionTopics=13;}
        static class drawable {static int msg_download=1,msg_info=2,msg_reorder=3,msg_list=4,msg_emoji_smiles=5,msg_discussion=6;}
    }
    static String getString(int n){return "text"+n;}
    static class FloatingDockConfig {static String tr(String ru,String en){return en;}}
    static String resolved(String key){return key;}
    static String rowTitle(BaseNekoSettingsActivity f,String key){return key;}
    // STUBS
    // RESULT
    // HELPER
    static BaseFragment open(SettingsSearchResult result){
        result.openRunnable.run();
        AndroidUtilities.flush();
        return presented.get(presented.size()-1);
    }
    static SettingsSearchResult find(ArrayList<SettingsSearchResult> results,String path){
        return results.stream().filter(r->path.equals(r.path2)).findFirst().orElseThrow();
    }
    static SettingsSearchResult findRow(ArrayList<SettingsSearchResult> results,String path,String key){
        return results.stream().filter(r->path.equals(r.path2)&&key.equals(r.searchTitle)).findFirst().orElseThrow();
    }
    static void verify(SettingsSearchResult result,Class<?> expectedType){
        provider=2;
        var first=open(result);
        expect(expectedType.isInstance(first),"wrong screen factory");
        expect(first.preferenceAtConstruction==2,"screen captured stale preferences when search was indexed");
        expect("target".equals(first.scrolled),"first navigation did not scroll");
        first.finished=true;
        provider=3;
        var second=open(result);
        expect(first!=second,"destroyed screen reused");
        expect(second.preferenceAtConstruction==3,"reopen did not get live preferences");
        expect("target".equals(second.scrolled),"reopen lost row navigation");
        second.finished=true;
    }
    public static void main(String[] args){
        provider=1;
        var results=onCreateSearchArray(fragment->AndroidUtilities.runOnUIThread(()->presented.add(fragment)));
        expect(MaterialSettingsListActivity.indexedAccount==UserConfig.selectedAccount,"legacy search API lost default account");
        var explicit=onCreateSearchArray(31,fragment->AndroidUtilities.runOnUIThread(()->presented.add(fragment)));
        expect(MaterialSettingsListActivity.indexedAccount==31,"explicit search source account was not forwarded to Settings List");
        UserConfig.selectedAccount=53;
        var listResult=explicit.stream().filter(r->r.guid==29902).findFirst().orElseThrow();
        var listFirst=open(listResult);listFirst.finished=true;var listSecond=open(listResult);
        expect(listFirst!=listSecond&&listFirst.getCurrentAccount()==31&&listSecond.getCurrentAccount()==31,
            "MSL root search lost the originating account after global selection changed");
        var pill=findRow(results,"PillStackSettingsActivity","activePills");
        var glyph=findRow(results,"OpenExteraGlyphActivity","OEGlyphNewMessage");
        expect(pill.guid!=glyph.guid,"real factory kept the previous overlapping position IDs");
        var hidden=findRow(results,"PillStackSettingsActivity","hiddenPills");
        provider=2;
        var reindexed=onCreateSearchArray(fragment->AndroidUtilities.runOnUIThread(()->presented.add(fragment)));
        expect(hidden.guid==findRow(reindexed,"PillStackSettingsActivity","hiddenPills").guid,"real factory changed history identity after a row position moved");
        var appearance=findRow(results,"Materialless1","headerSurface");
        var appearanceNew=findRow(reindexed,"Materialless1","headerSurface");
        expect(appearance.guid==appearanceNew.guid&&appearance.guid<0,"appearance factory changed recent ID with conditional row position");
        var appearanceTarget=(MateriallessSettingsActivity)open(appearance);
        expect(appearanceTarget.page==MateriallessSettingsActivity.PAGE_INTERFACE
                &&"headerSurface".equals(appearanceTarget.scrolled)&&appearanceTarget.preferenceAtConstruction==2,
                "stable history changed appearance jump");
        appearanceTarget.finished=true;provider=3;
        var appearanceAgain=(MateriallessSettingsActivity)open(appearanceNew);
        expect(appearanceAgain!=appearanceTarget&&"headerSurface".equals(appearanceAgain.scrolled)
                &&appearanceAgain.preferenceAtConstruction==3,"appearance route reused stale fragment or lost key");
        provider=2;
        expect("activePills".equals(open(pill).scrolled)&&"OEGlyphNewMessage".equals(open(glyph).scrolled),"stable IDs changed search destination");

        String[] keys={"replyColors","replyEmoji","replyBackground","unlimitedRecentStickersOption",
            "unlimitedSavedGifsOption","quickSwipeChannels","quickSwipeTopics"};
        int[] titleIds={R.string.OEChatsSearchReplyColors,R.string.OEChatsSearchReplyEmoji,R.string.OEChatsSearchReplyBackground,
            R.string.OEChatsSearchUnlimitedStickers,R.string.OEChatsSearchUnlimitedGifs,
            R.string.OEChatsSearchQuickTransitionChannels,R.string.OEChatsSearchQuickTransitionTopics};
        HashSet<Integer> nestedIds=new HashSet<>();
        for(int i=0;i<keys.length;i++){
            final int stable=0x8D150001+i;
            var matches=results.stream().filter(r->r.guid==stable).toList();
            expect(matches.size()==1,"missing or duplicate nested chat result "+keys[i]);
            var row=matches.getFirst();
            expect(nestedIds.add(row.guid)&&!isAmbiguousLegacySearchGuid(row.guid),"new nested id is not stable");
            expect(row.searchTitle.equals(getString(titleIds[i]))&&row.path2.equals(getString(R.string.OpenExteraChats)),"nested title or breadcrumb lost");
            provider=2;var first=(OpenExteraChatsActivity)open(row);
            expect(first.screen==OpenExteraChatsActivity.SCREEN_CHATS&&keys[i].equals(first.scrolled)&&first.preferenceAtConstruction==2,"wrong nested target");
            first.finished=true;provider=3;var second=(OpenExteraChatsActivity)open(row);
            expect(first!=second&&keys[i].equals(second.scrolled)&&second.preferenceAtConstruction==3,"nested route retained stale screen");
            expect(reindexed.stream().filter(r->r.guid==stable).count()==1,"nested id moved after reindexing");
        }
        verify(find(results,"Translator"),NekoTranslatorSettingsActivity.class);
        verify(find(results,"OpenExteraAppearanceActivity"),OpenExteraAppearanceActivity.class);
        var menus=(OpenExteraChatsActivity)open(find(results,"Chats1"));
        expect(menus.screen==OpenExteraChatsActivity.SCREEN_MENUS,"page arguments lost");
        var profile=(MateriallessSettingsActivity)open(find(results,"Materialless4"));
        expect(profile.page==MateriallessSettingsActivity.PAGE_LOCAL_PREMIUM,"page arguments lost");
    }
}
'''
    path = tmp_path / 'SettingsSearchFreshProbe.java'
    path.write_text(harness.replace('// STUBS', stubs).replace('// RESULT', result).replace('// HELPER', methods))
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(tmp_path), str(path)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'SettingsSearchFreshProbe'], check=True)


@pytest.mark.skipif(not shutil.which('javac'), reason='requires JDK')
def test_disclosure_arrow_and_recycled_navigation_row(tmp_path):
    settings = (JAVA / 'app/exteraless/settings/MateriallessSettingsActivity.java').read_text()
    preference = (JAVA / 'app/exteraless/settingslist/ExpressivePreference.java').read_text()
    binder = java_block(settings, 'public void onBindViewHolder(RecyclerView.ViewHolder holder, int position, boolean partial)')
    assert 'cell.setDisclosureState(row.expanded)' in binder
    setter = java_block(preference, 'public void setDisclosureState(Boolean expanded)')
    harness = r'''
class DisclosureArrowProbe {
    static class LocaleController {static boolean isRTL;}
    static class Image {float rotation;void setRotation(float value){rotation=value;}}
    Image arrow = new Image();
    // SETTER
    static void expect(boolean b){if(!b)throw new AssertionError("wrong arrow direction or stale disclosure state");}
    public static void main(String[] args) {
        var cell = new DisclosureArrowProbe();
        for (boolean rtl : new boolean[]{false,true}) {
            LocaleController.isRTL=rtl;
            cell.setDisclosureState(false);expect(cell.arrow.rotation==(rtl ? -90 : 90));
            cell.setDisclosureState(true);expect(cell.arrow.rotation==(rtl ? 90 : -90));
            cell.setDisclosureState(null);expect(cell.arrow.rotation==0);
        }
        cell.arrow=null;cell.setDisclosureState(true); // check cells have no arrow
    }
}
'''
    path = tmp_path / 'DisclosureArrowProbe.java'
    path.write_text(harness.replace('// SETTER', setter))
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(tmp_path), str(path)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'DisclosureArrowProbe'], check=True)
