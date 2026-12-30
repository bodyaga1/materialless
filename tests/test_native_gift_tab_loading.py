"""Regression coverage for native gifts tab binding and refresh lifecycle."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

UI = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
GIFTS = (UI / "Gifts/ProfileGiftsContainer.java").read_text()
STARS = (UI / "Stars/StarsController.java").read_text().split("public static class GiftsList implements IGiftsList", 1)[1]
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
    assert "mediaPages[a].emptyView.setVisibility(View.INVISIBLE)" in branch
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
