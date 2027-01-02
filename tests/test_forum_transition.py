"""Forum rail transition geometry, header hand-off, and gesture/anchor lifecycle."""
import subprocess
from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
DIALOGS = (ROOT / "DialogsActivity.java").read_text()
CELL = (ROOT / "Cells/DialogCell.java").read_text()
RAIL = (ROOT / "RightSlidingDialogContainer.java").read_text()
TOPICS = (ROOT / "TopicsFragment.java").read_text()


def test_staged_header_and_text_visibility(tmp_path):
    methods = java_block(RAIL, "static float forumHeaderAlpha(") + "\n" + java_block(CELL, "private static float forumRowContentAlpha(")
    java = """
class ForumTransitionTest {
    METHODS
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) {
        float previousMain = 1, previousTopic = 0, previousText = 1;
        for (int step=0; step<=100; step++) {
            float p=step/100f;
            float main=forumHeaderAlpha(1-p), topic=forumHeaderAlpha(p), text=forumRowContentAlpha(p);
            check(main >= 0 && main <= 1 && topic >= 0 && topic <= 1);
            check(main*topic == 0);
            check(main <= previousMain && topic >= previousTopic && text <= previousText);
            if (p>=.4f) check(text==0);
            previousMain=main; previousTopic=topic; previousText=text;
        }
        check(forumHeaderAlpha(0)==0 && forumHeaderAlpha(1)==1);
        check(forumRowContentAlpha(0)==1 && forumRowContentAlpha(1)==0);
    }
}
""".replace("METHODS",methods)
    file=tmp_path/"ForumTransitionTest.java"
    file.write_text(java)
    subprocess.run(["java", str(file)], check=True)


def test_transition_anchor_and_padding_are_consistent():
    start=java_block(DIALOGS, "public void setAnimationSupportView(")
    assert "getDecoratedBoundsWithMargins(child, decorated)" in start
    assert "decorated.bottom > padding" in start
    assert "forumTransitionAnchorOffset = maxTop - anchorListView.getPaddingTop()" in start
    assert "selectedDialogView" not in start
    assert "forumTransitionAnchorId = 0" in start
    assert "scrollToPositionWithOffset(anchorPosition, forumTransitionAnchorOffset)" in DIALOGS
    assert "viewPages[0].setTranslationY(-addH)" in DIALOGS
    assert "transitionPage.setTranslationY(0)" in DIALOGS
    assert "maxTop + view.getTop() - maxUndrawTop" in DIALOGS
    assert "maxBottom + view.getTop() - maxUndrawBottom" in DIALOGS
    assert "animationSupportViewsByDialogId.clear()" in DIALOGS
    assert "forumHeaderAlpha(1f - getRightSlidingProgress())" in DIALOGS


def test_gesture_cancel_and_layer_cleanup():
    assert "ev.getActionMasked() == MotionEvent.ACTION_CANCEL ||" in RAIL
    assert "swipeStartProgress - swipeBackX /" in RAIL
    assert "swipeStartProgress = openedProgress" in RAIL
    assert "((TopicsFragment) currentFragment).cancelForumRowPress()" in RAIL
    assert "recyclerListView.cancelClickRunnables(true)" in TOPICS
    assert "transitionPage.listView.cancelClickRunnables(true)" in DIALOGS
    close=java_block(RAIL, "private void clearClosedFragment()")
    for field in ("currentFragmentView", "currentFragmentFullscreenView", "currentActionBarView"):
        assert field+" = null" in close
    assert RAIL.count("clearClosedFragment();")==2
    assert "avatarContainer.getTitleTextView().setEllipsizeByGradient(false)" in TOPICS
    assert "canvas.clipRect(0, -translateY, rowWidth" in CELL
    assert "-(getMeasuredWidth() - dp(74)) * 0.7f * rightFragmentOpenedProgress" not in CELL
