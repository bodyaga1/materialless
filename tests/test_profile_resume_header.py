"""A pending profile rebind must never masquerade as a collapsed Materialless header."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
PROFILE = (ROOT / 'org/telegram/ui/ProfileActivity.java').read_text()


def test_own_dock_profile_receives_background_and_foreground_lifecycle():
    tabs = (ROOT / 'org/telegram/ui/MainTabsActivity.java').read_text()
    pager = (ROOT / 'org/telegram/ui/ViewPagerActivity.java').read_text()
    rv = (ROOT / 'androidx/recyclerview/widget/RecyclerView.java').read_text()
    create = java_block(tabs, 'protected BaseFragment createBaseFragmentAt(int position)')
    own = create[create.index('case "profile":'):create.index('case "chats":')]
    assert 'args.putBoolean("hasMainTabs", true)' in create
    assert 'args.putBoolean("my_profile", true)' in own
    assert 'new ProfileActivity(args)' in own
    assert 'super.onResume();' in java_block(tabs, 'public void onResume()')
    assert 'super.onPause();' in java_block(tabs, 'public void onPause()')
    assert 'isResumed = true;' in java_block(pager, 'public void onResume()')
    assert 'isResumed = false;' in java_block(pager, 'public void onPause()')
    assert 'isResumed ? visibilityByParent : 0' in java_block(pager, 'private void checkFragmentsVisibility()')
    visibility = java_block(pager, 'public void setVisibility(float visibilityByViewPage, float visibilityByParent,')
    assert 'fragment.onResume();' in visibility and 'fragment.onPause();' in visibility
    resume = java_block(PROFILE, 'public void onResume()')
    assert 'listAdapter.notifyDataSetChanged();' in resume and 'fixLayout();' in resume
    pending = java_block(rv, 'public boolean hasPendingAdapterUpdates()')
    assert 'mDataSetHasChangedAfterLayout' in pending and 'mAdapterHelper.hasPendingUpdates()' in pending
    child_layout = java_block(PROFILE, 'protected void onLayout(boolean changed, int l, int t, int r, int b)')
    assert child_layout.index('super.onLayout') < child_layout.index('checkListViewScroll();')
    assert 'profileHeaderScrollPending || hasPendingAdapterUpdates()' in child_layout
    # Layout step 3 only dispatches an onScrolled event if the row range has changed.
    assert 'if (didChildRangeChange' in java_block(rv, 'private void dispatchLayoutStep3()')


@pytest.mark.skipif(not shutil.which('javac'), reason='JDK required')
def test_resume_preserves_header_and_resyncs_after_same_range_layout(tmp_path):
    scroll = java_block(PROFILE, 'private void checkListViewScroll()')
    layout = java_block(PROFILE, 'protected void onLayout(boolean changed, int l, int t, int r, int b)')
    probe = tmp_path / 'ProfileResumeProbe.java'
    probe.write_text('''
import java.util.ArrayList;
class ProfileResumeProbe {
    static int dp(int d) { return d; }
    static class MathUtils { static float clamp(float x,float min,float max) {return Math.max(min, Math.min(max,x));} }
    static class RecyclerView { static final int NO_POSITION=-1; }
    static class View {
        static final int VISIBLE=0;
        int position, top;
        View(int p,int t){position=p;top=t;}
        int getTop(){return top;}
    }
    static class RecyclerListView {
        static class Holder {View itemView;Holder(View v){itemView=v;}int getAdapterPosition(){return itemView.position;}}
        int visibility;
        boolean pending;
        ArrayList<View> rows=new ArrayList<>(), next;
        int getVisibility(){return visibility;}
        int getChildCount(){return rows.size();}
        View getChildAt(int i){return rows.get(i);}
        int getChildAdapterPosition(View v){return v.position;}
        boolean hasPendingAdapterUpdates(){return pending;}
        Holder findContainingViewHolder(View v){return new Holder(v);}
        Holder findViewHolderForAdapterPosition(int p){for(View v:rows)if(v.position==p)return new Holder(v);return null;}
        int getMeasuredHeight(){return 800;}
        void invalidateAllPositions(){pending=true;for(View v:rows)v.position=RecyclerView.NO_POSITION;}
        void rebind(View... v){next=new ArrayList<>(java.util.Arrays.asList(v));}
        protected void onLayout(boolean changed,int l,int t,int r,int b){
            // RecyclerView updates adapter positions without dispatching onScrolled
            // when layout retains the same visible range.
            if(next!=null){rows=next;next=null;} pending=false;
        }
        void layout(){onLayout(false,0,0,400,800);}
    }
    class ProfileList extends RecyclerListView {
        ''' + layout + '''
    }
    static class SharedMedia {int getTop(){return 5;}void setVisibleHeight(int h){}}
    static class Bar {boolean isSearchFieldVisible(){return false;}}
    static class Top {int invalidations;void invalidate(){invalidations++;}}
    static class Manager {boolean pending; boolean hasPendingScrollPosition(){return pending;}}
    Manager layoutManager = new Manager();
    int savedScrollPosition=-1,savedScrollOffset;
    Object expressiveProfile=new Object(), avatarContainer2=new Object(), imageUpdater;
    ProfileList listView=new ProfileList();
    SharedMedia sharedMediaLayout=new SharedMedia(); Bar actionBar=new Bar(); Top topView=new Top();
    boolean sharedMediaLayoutAttached,openAnimationInProgress,transitionAnimationInProress,allowProfileAnimation,
        profileHeaderScrollPending,fragmentOpened=true;
    float headerRowsProgress,extraHeight=280f;
    int playProfileAnimation,sharedMediaRow=-1,reflows;
    void updateHeaderBlurViews(){} void setMediaHeaderVisible(boolean b){}
    int getActionsExtraHeight(){return 92;}
    void needLayout(boolean animated){reflows++;}
    void updateBottomButtonY(){}
    ''' + scroll + '''
    void ck(boolean value){if(!value)throw new AssertionError("height="+extraHeight+" blur="+headerRowsProgress);}
    void run(){
        listView.rows.add(new View(0,280)); listView.rows.add(new View(1,370));
        checkListViewScroll(); ck(extraHeight==280 && headerRowsProgress==0);
        listView.invalidateAllPositions();
        checkListViewScroll(); ck(extraHeight==280 && headerRowsProgress==0 && profileHeaderScrollPending && reflows==0);
        listView.rebind(new View(0,320),new View(1,410)); listView.layout();
        ck(extraHeight==320 && !profileHeaderScrollPending && headerRowsProgress==0 && reflows==1);
        // Missing positions even after pending flag clears cannot collapse the card.
        listView.invalidateAllPositions();listView.pending=false;
        checkListViewScroll();ck(extraHeight==320 && profileHeaderScrollPending);
        listView.rebind(new View(0,110),new View(1,200));listView.layout();
        ck(extraHeight==110 && !profileHeaderScrollPending);
        // A queued passive hero offset must land before we use stale valid rows.
        savedScrollPosition=0;savedScrollOffset=110;layoutManager.pending=true;
        listView.rows.get(0).top=0;checkListViewScroll();ck(extraHeight==110);
        layoutManager.pending=false;savedScrollPosition=-1;
        // Legitimate collapse while scrolling or returning to scrolled profile.
        listView.invalidateAllPositions();checkListViewScroll();ck(extraHeight==110);
        listView.rebind(new View(1,0),new View(2,120));listView.layout();
        ck(extraHeight==0 && headerRowsProgress==1 && !profileHeaderScrollPending);
        listView.invalidateAllPositions();checkListViewScroll();ck(extraHeight==0);
        listView.rebind(new View(0,0),new View(1,80));listView.layout();ck(extraHeight==0);
        // A pulled-down photo's exact geometry survives rebinding, nothing forces full-card height.
        listView.rows.get(0).top=490;checkListViewScroll();ck(extraHeight==490);
        listView.rows.clear();listView.pending=true;checkListViewScroll();ck(extraHeight==490);
        listView.rebind(new View(0,510));listView.layout();ck(extraHeight==510);
        // Native route stays unchanged; only the Materialless header uses the guard.
        expressiveProfile=null;listView.invalidateAllPositions();checkListViewScroll();ck(extraHeight==0);
    }
    public static void main(String[] args){new ProfileResumeProbe().run();}
}
''')
    subprocess.run(['javac', str(probe)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'ProfileResumeProbe'], check=True)
