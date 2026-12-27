"""Verify the dock pager yields to the profile's pull-to-open gesture."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

UI = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"


def test_vertical_avatar_pull_cannot_become_a_tab_swipe(tmp_path):
    java = shutil.which("java")
    if not java:
        pytest.skip("JDK required")
    profile = (UI / "ProfileActivity.java").read_text()
    pager = (UI / "Components/ViewPagerFixed.java").read_text()
    main_tabs = (UI / "MainTabsActivity.java").read_text()
    assert "delegate.canParentTabsSlide(ev, forward)" in java_block(main_tabs, "private boolean canScrollInternal(")
    start = java_block(pager, "private boolean prepareForMoving(")
    assert "canScrollForward(ev)" in start and "canScrollBackward(ev)" in start
    gate = java_block(profile, "public boolean canParentTabsSlide(")
    probe = tmp_path / "ProfileTabSwipe.java"
    probe.write_text("public class ProfileTabSwipe {\n" + gate + """
        static class MotionEvent {}
        static class RecyclerView {
            static final int SCROLL_STATE_DRAGGING = 1;
            int state;
            int getScrollState() { return state; }
        }
        RecyclerView listView = new RecyclerView();
        boolean nativeSwipeAllowed = true;
        boolean isSwipeBackEnabled(MotionEvent event) { return nativeSwipeAllowed; }
        public static void main(String[] args) {
            var profile = new ProfileTabSwipe();
            var event = new MotionEvent();
            profile.listView.state = RecyclerView.SCROLL_STATE_DRAGGING;
            if (profile.canParentTabsSlide(event, false) || profile.canParentTabsSlide(event, true)) {
                throw new AssertionError("Avatar pull was stolen by the parent pager");
            }
            profile.listView.state = 0;
            if (!profile.canParentTabsSlide(event, false) || !profile.canParentTabsSlide(event, true)) {
                throw new AssertionError("New horizontal swipe was blocked");
            }
            profile.nativeSwipeAllowed = false;
            if (profile.canParentTabsSlide(event, false)) {
                throw new AssertionError("Existing avatar gallery veto was bypassed");
            }
        }
    }
""")
    subprocess.run([java, str(probe)], check=True, timeout=30)
