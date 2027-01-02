"""Regression coverage for native gifts tab binding and refresh lifecycle."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

UI = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
GIFTS = (UI / "Gifts/ProfileGiftsContainer.java").read_text()
CONTROLLER = (UI / "Stars/StarsController.java").read_text()
STARS = CONTROLLER.split("public static class GiftsList implements IGiftsList", 1)[1]
MEDIA = (UI / "Components/SharedMediaLayout.java").read_text()


def test_native_empty_view_is_bound_to_actual_page_kind():
    bind = java_block(GIFTS, "public void bind(boolean isCollection, StarsController.GiftsList list)")
    assert bind.index("this.isCollection = isCollection") < bind.index("updateEmptyView()")
    assert bind.index("this.list = list") < bind.index("updateEmptyView()")
    assert "if (isCollection ? emptyView2 == null : emptyView1 == null)" in bind
    empty = java_block(GIFTS, "private void updateEmptyView()")
    assert "if (!isCollection)" in empty
    assert "listView.setEmptyView(emptyView1)" in empty
    assert "listView.setEmptyView(emptyView2)" in empty
    assert "list.retryLoad()" in empty and "parent.addGifts()" in empty


def test_native_grid_inserts_real_gifts_only_when_available():
    fill = java_block(GIFTS, "public void fillItems(ArrayList<UItem> items, UniversalAdapter adapter)")
    assert "if (list.gifts.isEmpty() && list.endReached && !list.loading)" in fill
    assert fill.index("list.gifts.isEmpty()") < fill.index("UItem.asSpace")
    assert "GiftSheet.GiftCell.Factory.asStarGift" in fill
    assert "FlickerLoadingView.STAR_GIFT" in fill
    assert "ProfileGiftsInfo" in fill


def test_request_failure_retry_not_automatic_loop():
    load = java_block(STARS, "public void load()")
    assert "if (loading || endReached) return;" in load
    assert "loadFailed = false;" in load and "loadFailed = true;" in load
    retry = java_block(STARS, "public void retryLoad()")
    assert "if (!loadFailed || loading) return;" in retry
    assert retry.index("endReached = false") < retry.index("load()") < retry.index("notifyUpdate()")
    assert "gifts.clear()" not in retry


def test_viewport_rehosts_real_gifts_and_refreshes_missed_notifications():
    branch = MEDIA.split("} else if (mediaPages[a].selectedType == TAB_GIFTS) {", 1)[1].split("updateProgressViewLayout", 1)[0]
    assert "mediaPages[a].addView(giftsContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL))" in branch
    assert "mediaPages[a].listView.hide()" in branch
    assert "mediaPages[a].emptyView.setVisibility(View.GONE, false)" in branch
    assert "giftsContainer.refreshViewport()" in branch
    switch = java_block(MEDIA, "private void switchToCurrentSelectedMode(boolean animated)")
    assert "if (mediaPages[a].selectedType != TAB_GIFTS) {" in switch
    assert switch.index("mediaPages[a].listView.show();") < switch.index("setPageOverscan(")
    attach = java_block(GIFTS, "protected void onAttachedToWindow()")
    assert attach.index("addWeakObserver") < attach.index("update(false)")
    assert "list.load()" in attach


@pytest.mark.skipif(not shutil.which("javac"), reason="host JDK required")
def test_actual_page_update_retries_until_recycler_can_refresh(tmp_path):
    method = java_block(GIFTS, "public void update(boolean animated)")
    probe = tmp_path / "NativeGiftRefreshProbe.java"
    probe.write_text("""
public class NativeGiftRefreshProbe {
    static class Adapter {
        int updates; boolean animated;
        void update(boolean animated) { updates++; this.animated = animated; }
    }
    static class Recycler {
        Adapter adapter = new Adapter();
        boolean computing, canScroll;
        int reset;
        Runnable pending;
        void removeCallbacks(Runnable r) { if (pending == r) pending = null; }
        void postOnAnimation(Runnable r) { pending = r; }
        boolean isComputingLayout() { return computing; }
        boolean canScrollVertically(int direction) { return canScroll; }
        void scrollToPosition(int p) { reset++; }
        void frame() { Runnable r = pending; pending = null; if (r != null) r.run(); }
    }
    Recycler listView = new Recycler();
    Runnable deferredUpdate = () -> update(false);
    int emptyUpdates;
    void updateEmptyState() { emptyUpdates++; }
""" + method + """
    static void expect(boolean v) { if (!v) throw new AssertionError(); }
    public static void main(String[] args) {
        NativeGiftRefreshProbe p = new NativeGiftRefreshProbe();
        p.listView.computing = true;
        p.update(true);
        p.update(true); // coalesce notifications during layout
        p.listView.frame();
        expect(p.listView.pending != null && p.listView.adapter.updates == 0);
        p.listView.computing = false;
        p.listView.frame();
        expect(p.listView.adapter.updates == 1 && p.emptyUpdates == 1 && p.listView.reset == 1);
        p.listView.canScroll = true;
        p.update(true);
        expect(p.listView.adapter.updates == 2 && p.listView.adapter.animated && p.listView.reset == 1);
    }
}
""")
    subprocess.run(["javac", "-d", str(tmp_path), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "NativeGiftRefreshProbe"], check=True)

def test_gift_results_reach_main_tab_and_profile_even_with_stale_full_info():
    update = java_block(MEDIA, "public void updateTabs(boolean animated)")
    assert "giftsContainer.hasLoadedGifts()" in update
    assert "reconcileSelectedPage()" in update
    assert MEDIA.count("::reconcileSelectedPage") >= 3
    assert "giftsContainer.isAllGiftsList(args[1])" in MEDIA
    profile = (UI / "ProfileActivity.java").read_text()
    assert "sharedMediaLayout.giftsContainer.hasLoadedGifts()" in profile
    assert "sharedMediaLayout.giftsContainer.isAllGiftsList(args[1])" in profile
    assert "new Pair<>(currentAccount, dialogId)" in java_block(GIFTS, "public CharSequence getLastEmojis(")
    assert "if (!hasFilters()) unfilteredCount = totalCount;" in java_block(STARS, "public void load()")
    assert "item.id == RETRY_PAGE" in java_block(GIFTS, "public void onItemClick(")
    assert "page.listView.getChildCount() == 0" in java_block(GIFTS, "public void recoverMissingGrid()")
    assert "update(true);" in java_block(GIFTS, "public void setHasTabs(")


@pytest.mark.skipif(not shutil.which("javac"), reason="host JDK required")
def test_pager_rehosts_gifts_only_when_transition_settles(tmp_path):
    method = java_block(MEDIA, "private void reconcileSelectedPage()")
    probe = tmp_path / "GiftPagerProbe.java"
    probe.write_text("""
class GiftPagerProbe {
    static final int TAB_GIFTS = 14;
    static class MediaPage { int selectedType; }
    static class Strip {
        boolean animating;
        boolean isAnimatingIndicator() {return animating;}
    }
    static class Gifts {
        Object parent;
        int recoveries;
        Object getParent() { return parent; }
        void recoverMissingGrid() { recoveries++; }
    }
    Strip scrollSlidingTextTabStrip = new Strip();
    MediaPage[] mediaPages = {new MediaPage(), new MediaPage()};
    Gifts giftsContainer = new Gifts();
    boolean tabsAnimationInProgress, startedTracking;
    int tab = TAB_GIFTS, switches;
    int getSelectedTab() { return tab; }
    void switchToCurrentSelectedMode(boolean animated) {
        switches++;
        if (mediaPages[0].selectedType == TAB_GIFTS) giftsContainer.parent = mediaPages[0];
    }
""" + method + """
    static void expect(boolean v) { if (!v) throw new AssertionError(); }
    public static void main(String[] args) {
        GiftPagerProbe p = new GiftPagerProbe();
        p.mediaPages[0].selectedType = TAB_GIFTS;
        p.giftsContainer.parent = p.mediaPages[1]; // selected label but gift grid hosted in hidden page
        p.startedTracking = true;
        p.reconcileSelectedPage();
        expect(p.switches == 0 && p.giftsContainer.parent == p.mediaPages[1]);
        p.startedTracking = false;
        p.scrollSlidingTextTabStrip.animating = true;
        p.reconcileSelectedPage();
        expect(p.switches == 0);
        p.scrollSlidingTextTabStrip.animating = false;
        p.reconcileSelectedPage();
        expect(p.switches == 1 && p.giftsContainer.parent == p.mediaPages[0] && p.giftsContainer.recoveries == 1);
        p.reconcileSelectedPage();
        expect(p.switches == 1);
        p.tab = 0;
        p.reconcileSelectedPage();
        expect(p.switches == 2 && p.mediaPages[0].selectedType == 0);
    }
}
""")
    subprocess.run(["javac", "-d", str(tmp_path), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "GiftPagerProbe"], check=True)


@pytest.mark.skipif(not shutil.which("javac"), reason="host JDK required")
def test_user_full_does_not_cancel_loading_or_filtered_gifts(tmp_path):
    method = java_block(CONTROLLER, "public void invalidateProfileGifts(TLRPC.UserFull userFull)")
    probe = tmp_path / "GiftCountProbe.java"
    probe.write_text("""
class GiftCountProbe {
    static class TLRPC {
        static class UserFull { long id = 1; int stargifts_count = 5; }
    }
    static class GiftsList {
        boolean loading, filters, hasLoadedPage, loadFailed, shown;
        int totalCount, invalidations, retries;
        boolean hasFilters() {return filters;}
        void invalidate(boolean load) {invalidations++;}
        void retryLoad() {retries++;}
    }
    static class GiftsCollections {
        boolean loading;
        void invalidate(boolean load) {}
    }
    java.util.HashMap<Long,GiftsCollections> giftCollections = new java.util.HashMap<>();
    GiftsList list = new GiftsList();
    GiftsList getProfileGiftsList(long id, boolean create) {return list;}
""" + method + """
    static void expect(boolean v) { if (!v) throw new AssertionError(); }
    public static void main(String[] args) {
        GiftCountProbe p = new GiftCountProbe();
        TLRPC.UserFull full = new TLRPC.UserFull();
        p.list.loading = true;
        p.invalidateProfileGifts(full);
        expect(p.list.invalidations == 0);
        p.list.loading = false;
        p.invalidateProfileGifts(full);
        expect(p.list.invalidations == 0);
        p.list.hasLoadedPage = true;
        p.list.filters = true;
        p.invalidateProfileGifts(full);
        expect(p.list.invalidations == 0);
        p.list.filters = false;
        p.invalidateProfileGifts(full);
        expect(p.list.invalidations == 1);
        p.list.totalCount = 5;
        p.invalidateProfileGifts(full);
        expect(p.list.invalidations == 1);
        p.list.hasLoadedPage = false;
        p.list.loadFailed = p.list.shown = true;
        p.invalidateProfileGifts(full);
        expect(p.list.retries == 1);
    }
}
""")
    subprocess.run(["javac", "-d", str(tmp_path), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "GiftCountProbe"], check=True)


def test_pagination_and_collection_requests_terminate_safely():
    load = java_block(STARS, "public void load()")
    assert "gifts.size() >= totalCount" in load
    assert "TextUtils.isEmpty(lastOffset)" in load
    assert "TextUtils.equals(requestedOffset, lastOffset)" in load
    collections = java_block(CONTROLLER, "public static class GiftsCollections")
    request = java_block(collections, "public void load()")
    assert request.index("if (reqId[0] != currentRequestId) return;") < request.index("loading = false;")
    assert request.index("loading = false;") < request.index("if (res instanceof TL_stars.TL_starGiftCollections)")
