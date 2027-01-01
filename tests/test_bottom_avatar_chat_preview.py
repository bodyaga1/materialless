"""Bottom avatar preview must be live, independently scrollable and read-only."""
from pathlib import Path
import unittest
import shutil
import subprocess
import tempfile
from java_source import java_block

UI = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
CHAT = (UI / "ChatActivity.java").read_text()
DIALOGS = (UI / "DialogsActivity.java").read_text()
LAYOUT = (UI / "ActionBar/ActionBarLayout.java").read_text()
POPUP = (UI / "ActionBar/ActionBarPopupWindow.java").read_text()
TILE = (UI / "ActionBar/ActionBarMenuSubItem.java").read_text()

class BottomAvatarChatPreviewTest(unittest.TestCase):
    def test_scoped_entry_points(self):
        self.assertIn("return showChatPreview(cell, true);", DIALOGS)
        self.assertIn("return showChatPreview(cell, false);", DIALOGS)
        self.assertIn("avatarPreview && !isCommunityCell && !onlySelect", DIALOGS)
        self.assertIn("chatActivity1.bottomAvatarPreview = bottomPreview;", DIALOGS)
        self.assertIn("!bottomPreview && AndroidUtilities.displaySize.x > AndroidUtilities.displaySize.y", DIALOGS)
        self.assertIn("presentFragmentAsPreviewWithMenu(previewActivity[0] = chatActivity1, previewMenu[0])", DIALOGS)
        self.assertIn("parentFragment.showChatPreview(cell, true)", (UI / "Adapters/DialogsAdapter.java").read_text())
        self.assertIn("parentFragment.showChatPreview(this, true)", (UI / "Cells/DialogCell.java").read_text())

    def test_live_scroll_and_explicit_entry(self):
        self.assertIn("containerViewBack.addView(wrappedView)", LAYOUT)
        self.assertIn("layoutParams.topMargin = bottom - layoutParams.height", LAYOUT)
        self.assertIn("layoutParams.topMargin = getMeasuredHeight()", LAYOUT.replace("menuParams.topMargin", "layoutParams.topMargin"))
        self.assertIn("&& !pressActionBar && MathUtils.distance", CHAT)
        self.assertIn("return super.dispatchTouchEvent(ev) || r;", CHAT)
        self.assertIn("if (ev.getY() < y) parentLayout.expandPreviewFragment();", CHAT)
        self.assertIn("openItem.setOnClickListener(v -> parentLayout.expandPreviewFragment())", DIALOGS)
        self.assertIn("AndroidUtilities.removeFromParent(previewMenu)", java_block(LAYOUT, "public void expandPreviewFragment()"))

    def test_no_preview_read_acknowledgement_or_draft_save(self):
        self.assertIn("return bottomAvatarPreview;", java_block(CHAT, "private boolean isBottomAvatarPreview()"))
        self.assertIn("if (isBottomAvatarPreview()) return;", java_block(CHAT, "public void saveDraft()"))
        self.assertIn("if (!isBottomAvatarPreview()) getMessagesController().markDialogAsReadNow", java_block(CHAT, "public void onPause()"))
        self.assertIn("if (isBottomAvatarPreview() || object == null)", java_block(CHAT, "private void markSponsoredAsRead("))
        self.assertIn("!isBottomAvatarPreview() && messageObject != null && fragmentOpened", CHAT)
        self.assertIn("!paused && !inPreviewMode", CHAT)
        self.assertIn("bottomAvatarPreview = false;", java_block(CHAT, "public void setInPreviewMode("))

    def test_menu_actions_keep_confirmation(self):
        self.assertIn("performSelectedDialogsAction(dialogIdArray, delete, false, false);", DIALOGS)
        self.assertIn("AlertsCreator.createClearOrDeleteDialogAlert(DialogsActivity.this", DIALOGS)
        self.assertIn("previewMenu[0].setBottomChatPreview()", DIALOGS)
        self.assertIn("previewMenu[0].layoutBottomChatPreviewTiles", DIALOGS)
        self.assertIn("row.addView(item, lp)", POPUP)
        self.assertIn("linearLayout.addView(item, lp)", POPUP)
        self.assertIn("getSwipeBack().openForeground(foldersMenu[0])", DIALOGS)
        self.assertIn("getSwipeBack().closeForeground()", DIALOGS)
        self.assertIn("scrollViewForBottomPreview(foldersMenuView)", DIALOGS)

    def test_reduced_motion_and_outside_dismiss(self):
        self.assertIn("previewMenu.bottomChatPreview && !routeMotionEnabled", LAYOUT)
        self.assertIn("if (bottomPreview && !routeMotionEnabled)", java_block(LAYOUT, "public void expandPreviewFragment()"))
        self.assertIn("if (ev.getY() < bottomPreviewSheetTop())", LAYOUT)
        self.assertIn("else if (action == MotionEvent.ACTION_UP && dy > dp(48)) finishPreviewFragment();", LAYOUT)
        self.assertIn("drawBottomChatPreviewSheet(canvas)", LAYOUT)
        self.assertIn("new float[]{radius, radius, radius, radius, 0, 0, 0, 0}", LAYOUT)
        self.assertIn("return super.dispatchTouchEvent(ev) || ev.getY() >= bottomPreviewSheetTop()", LAYOUT)
        self.assertIn("setBackground(null)", java_block(POPUP, "public void setBottomChatPreview()"))

    @unittest.skipUnless(shutil.which("java"), "JDK required")
    def test_drag_preview_stretches_up_and_follows_down_without_moving_actions(self):
        method = java_block(LAYOUT, "private void applyBottomPreviewDrag(")
        harness = """
class BottomPreviewDragTest {
    static int dp(int d) { return d; }
    static class AndroidUtilities { static int statusBarHeight = 24; }
    static class MathUtils { static float clamp(float x, float lo, float hi) { return Math.max(lo, Math.min(hi, x)); } }
    static class FrameLayout { static class LayoutParams { int topMargin = 140, height = 220; } }
    static class View {
        final FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams();
        FrameLayout.LayoutParams getLayoutParams() { return lp; }
        void setLayoutParams(FrameLayout.LayoutParams v) { assert v == lp; }
    }
    float bottomPreviewDragDistance, translationY;
    int bottomPreviewStartTop = 140, bottomPreviewStartHeight = 220, invalidations;
    void setTranslationY(float y) { translationY = y; }
    void invalidate() { invalidations++; }
    // METHOD
    public static void main(String[] args) {
        BottomPreviewDragTest t = new BottomPreviewDragTest(); View live = new View();
        // Upward movement expands the actual live chat with its bottom anchored.
        t.applyBottomPreviewDrag(live, -40);
        assert live.lp.topMargin == 100 && live.lp.height == 260;
        assert live.lp.topMargin + live.lp.height == 360 && t.translationY == 0;
        t.applyBottomPreviewDrag(live, -900);
        assert live.lp.topMargin == 52 && live.lp.topMargin + live.lp.height == 360;
        // Reversing the gesture restores size and then moves the sheet down.
        t.applyBottomPreviewDrag(live, 75);
        assert live.lp.topMargin == 140 && live.lp.height == 220 && t.translationY == 75;
        t.applyBottomPreviewDrag(live, 0);
        assert live.lp.topMargin == 140 && live.lp.height == 220 && t.translationY == 0;
        assert t.invalidations == 4;
    }
}
"""
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "BottomPreviewDragTest.java"
            path.write_text(harness.replace("// METHOD", method.replace("ActionBarLayout.this.invalidate();", "")))
            subprocess.run(["java", "-ea", str(path)], check=True)
        touch = java_block(LAYOUT, "public boolean dispatchTouchEvent(MotionEvent ev)")
        self.assertIn("super.dispatchTouchEvent(cancel)", touch)
        self.assertIn("settleBottomPreviewDrag(live)", touch)
        self.assertIn("action == MotionEvent.ACTION_UP && dy < -dp(48)", touch)
        self.assertIn("action == MotionEvent.ACTION_UP && dy > dp(48)", touch)
        self.assertIn("ev.getY() < live.getTop() + ActionBar.getCurrentActionBarHeight()", touch)
        self.assertIn("ev.getY() >= live.getBottom()", touch)
        self.assertIn("!previewMenu.canScrollBottomPreviewMenu()", touch)
        self.assertEqual(LAYOUT.count("bottomPreviewCloseStartY + dp(60) * (1f - clampedReverseInterpolated)"), 2)

    def test_bottom_preview_expansion_keeps_menu_and_reflows_live_chat_until_end(self):
        expand = java_block(LAYOUT, "private void animateBottomPreviewExpansion()")
        self.assertIn("final int newTop = Math.round(lerp(top, targetTop, f))", expand)
        self.assertIn("final int newHeight = Math.round(lerp(height, targetHeight, f))", expand)
        self.assertIn("menu.setTranslationY(menu.getHeight() * f)", expand)
        self.assertIn("MaterialMotion.duration(440)", expand)
        self.assertIn("MaterialMotion.easing(CubicBezierInterpolator.EASE_OUT)", expand)
        self.assertIn("live.isLaidOut() ? live.getTop() : lp.topMargin", expand)
        self.assertIn("Math.min(top, Math.max(0, statusInset - owner.getPaddingTop()))", expand)
        self.assertIn("owner.getHeight() - owner.getPaddingTop() - owner.getPaddingBottom() - targetTop", expand)
        self.assertIn("bottomPreviewExpandProgress = 0f;", expand)
        self.assertIn(".30f * (1f - bottomPreviewExpandProgress)", LAYOUT)
        self.assertIn("menu.setAlpha(1f - f)", expand)
        self.assertIn("previewBackgroundDrawable.setAlpha(Math.round(dim * (1f - f)))", expand)
        self.assertGreater(expand.index("AndroidUtilities.removeFromParent(menu)"), expand.index("public void onAnimationEnd("))
        self.assertGreater(expand.index("fragment.setInPreviewMode(false)"), expand.index("public void onAnimationEnd("))
        self.assertIn("bottomPreviewExpandAnimator.end()", java_block(LAYOUT, "private void endPreviewExpandAnimation()"))
        self.assertIn("bottomPreview && routeMotionEnabled", java_block(LAYOUT, "public void expandPreviewFragment()"))

    def test_reveal_does_not_cross_most_of_the_screen_in_first_three_frames(self):
        import re
        bezier = (UI / "Components/CubicBezierInterpolator.java").read_text()
        expand = java_block(LAYOUT, "private void animateBottomPreviewExpansion()")
        duration = int(re.search(r"bottomPreviewExpandAnimator.setDuration\(MaterialMotion.duration\((\d+)\)", expand).group(1))
        curve = re.search(r"bottomPreviewExpandAnimator.setInterpolator\(MaterialMotion.easing\(CubicBezierInterpolator.(\w+)\)", expand).group(1)

        def progress(name, milliseconds, length):
            x1, y1, x2, y2 = map(float, re.search(r"\b" + name + r" = new CubicBezierInterpolator\(([^)]+)\)", bezier).group(1).split(","))
            def coordinate(t, first, second):
                return 3 * (1-t)**2*t*first + 3*(1-t)*t*t*second + t**3
            lo, hi = 0., 1.
            for _ in range(32):
                t = (lo + hi) / 2
                if coordinate(t, x1, x2) < milliseconds / length:
                    lo = t
                else:
                    hi = t
            return coordinate((lo + hi) / 2, y1, y2)

        samples = [progress(curve, t, duration) for t in range(0, duration+1, 8)]
        self.assertTrue(all(b >= a for a, b in zip(samples, samples[1:])))
        self.assertLess(progress(curve, 50, duration), .25)
        self.assertLess(progress(curve, 100, duration), .4)
        self.assertGreater(progress("EASE_OUT_QUINT", 100, 300), .8)
        self.assertAlmostEqual(progress(curve, duration, duration), 1.)

    @unittest.skipUnless(shutil.which("java"), "JDK required")
    def test_outside_tap_up_does_not_finish_bottom_preview_close_early(self):
        methods = "\n".join(java_block(LAYOUT, signature) for signature in (
            "public boolean checkTransitionAnimation()", "public void finishPreviewFragment()",
        ))
        harness = """
class BottomPreviewDismissTest {
    static class Menu { boolean bottomChatPreview = true; }
    static class AndroidUtilities { static void cancelRunOnUIThread(Runnable r) {} }
    boolean inPreviewMode = true, transitionAnimationPreviewMode, transitionAnimationInProgress;
    long transitionAnimationStartTime;
    Menu previewMenu = new Menu();
    Runnable onCloseAnimationEndRunnable, delayedOpenAnimationRunnable;
    int closes, completions;
    void closeLastFragment(boolean animated) {
        assert animated;
        closes++;
        transitionAnimationInProgress = true;
        transitionAnimationStartTime = System.currentTimeMillis();
        onCloseAnimationEndRunnable = () -> {};
    }
    void onAnimationEndCheck(boolean forced) {
        assert forced;
        completions++;
        transitionAnimationInProgress = false;
        onCloseAnimationEndRunnable = null;
        inPreviewMode = false;
    }
    // METHODS
    public static void main(String[] args) {
        BottomPreviewDismissTest p = new BottomPreviewDismissTest();
        // The real outside ACTION_DOWN calls finishPreviewFragment. Its following
        // ACTION_UP and intercept checks must leave the dismissal animation running.
        p.finishPreviewFragment();
        assert p.closes == 1;
        for (int i = 0; i < 10; i++) assert p.checkTransitionAnimation();
        p.finishPreviewFragment();
        assert p.closes == 1 && p.completions == 0;
        // Existing stuck-animation recovery still works, not an infinite input lock.
        p.transitionAnimationStartTime -= 2000;
        assert !p.checkTransitionAnimation() && p.completions == 1;
        p.finishPreviewFragment();
        assert p.closes == 1;
        // Keep legacy preview behavior and the opening-preview guard unchanged.
        BottomPreviewDismissTest legacy = new BottomPreviewDismissTest();
        legacy.previewMenu.bottomChatPreview = false;
        legacy.finishPreviewFragment();
        assert !legacy.checkTransitionAnimation() && legacy.completions == 1;
        BottomPreviewDismissTest opening = new BottomPreviewDismissTest();
        opening.transitionAnimationPreviewMode = true;
        opening.transitionAnimationInProgress = true;
        assert !opening.checkTransitionAnimation() && opening.completions == 0;
    }
}
"""
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "BottomPreviewDismissTest.java"
            path.write_text(harness.replace("// METHODS", methods))
            subprocess.run(["java", "-ea", str(path)], check=True)

    def test_preview_blur_has_terminal_cleanup_independent_of_spring_direction(self):
        main_tabs = (UI / "MainTabsActivity.java").read_text()
        self.assertIn("onParentBecomeFullyVisible()", java_block(main_tabs, "public void onBecomeFullyVisible()"))
        for signature in ("public void onParentBecomeFullyVisible()", "public void onBecomeFullyVisible()", "public void onResume()"):
            self.assertIn("clearPreviewBlurWhenIdle();", java_block(DIALOGS, signature))
        self.assertIn("preview ? MathUtils.clamp(springProgress, 0f, 1f) : springProgress", LAYOUT)
        self.assertIn("newFragment.onTransitionAnimationProgress(true, callbackProgress)", LAYOUT)
        self.assertIn("oldFragment.onTransitionAnimationProgress(false, callbackProgress)", LAYOUT)
        self.assertEqual(java_block(DIALOGS, "public boolean showChatPreview(DialogCell cell, boolean avatarPreview)").count("if (!shown) clearPreviewBlurWhenIdle();"), 2)

    @unittest.skipUnless(shutil.which("java"), "JDK required")
    def test_preview_overlay_released_even_without_child_animation_end(self):
        methods = "\n".join(java_block(DIALOGS, signature) for signature in (
            "public void onParentBecomeFullyVisible()", "private void clearPreviewBlurWhenIdle()",
            "private void clearPreviewBlur()",
        ))
        harness = """
class PreviewBlurTest {
    interface Delegate { void onParentBecomeFullyVisible(); }
    static class View {
        static final int VISIBLE = 0, GONE = 8;
        int visibility = VISIBLE;
        Object background = new Object();
        float alpha = 1f;
        int getVisibility() { return visibility; }
        void setVisibility(int value) { visibility = value; }
        void setBackground(Object value) { background = value; }
        void setAlpha(float value) { alpha = value; }
    }
    static class Layout {
        boolean preview;
        boolean isInPreviewMode() { return preview; }
    }
    static class Dialogs implements Delegate {
        View blurredView = new View();
        Layout parentLayout = new Layout();
        int dockUpdates;
        void checkUi_mainTabsVisible() { dockUpdates++; }
        // METHODS
    }
    public static void main(String[] args) {
        Dialogs d = new Dialogs();
        d.parentLayout.preview = true;
        d.onParentBecomeFullyVisible();
        assert d.blurredView.visibility == View.VISIBLE;
        assert d.blurredView.background != null;
        assert d.dockUpdates == 0;
        // Same parent tab stayed resumed and skipped the child animation end.
        d.parentLayout.preview = false;
        d.onParentBecomeFullyVisible();
        assert d.blurredView.visibility == View.GONE;
        assert d.blurredView.background == null;
        assert d.blurredView.alpha == 0f;
        assert d.dockUpdates == 1;
        d.onParentBecomeFullyVisible();
        assert d.dockUpdates == 1;
        d.blurredView = new View();
        d.onParentBecomeFullyVisible();
        assert d.blurredView.visibility == View.GONE && d.dockUpdates == 2;
        d.blurredView = new View();
        d.parentLayout = null;
        d.onParentBecomeFullyVisible();
        assert d.blurredView.visibility == View.GONE && d.dockUpdates == 3;
        d.blurredView = null;
        d.onParentBecomeFullyVisible();
        assert d.dockUpdates == 3;
    }
}
"""
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "PreviewBlurTest.java"
            path.write_text(harness.replace("// METHODS", methods))
            subprocess.run(["java", "-ea", str(path)], check=True)

    @unittest.skipUnless(shutil.which("java"), "JDK required")
    def test_action_tile_grouping_at_all_counts_and_accessible_widths(self):
        methods = "\n".join(java_block(POPUP, signature) for signature in (
            "static boolean bottomPreviewUsesTwoColumns(", "static boolean bottomPreviewCompactTile(",
        ))
        harness = """
class TileGroupingTest {
    // METHODS
    public static void main(String[] args) {
        for (int width = 180; width <= 900; width += 10) {
            for (float scale : new float[]{1f, 1.4f, 1.65f, 2f}) {
                boolean paired = bottomPreviewUsesTwoColumns(width, 280, scale);
                assert paired == (width >= 280 && scale < 1.65f);
                for (int count = 2; count < 10; count++) {
                    int compact = 0;
                    for (int i = 0; i < count; i++) {
                        boolean tile = bottomPreviewCompactTile(i, count, paired);
                        if (i == 0 || i == count - 1 || !paired) assert !tile;
                        if (tile) compact++;
                    }
                    assert compact == (paired ? ((count - 2) / 2) * 2 : 0);
                }
            }
        }
        assert bottomPreviewCompactTile(1, 6, true);
        assert bottomPreviewCompactTile(4, 6, true);
    }
}
"""
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "TileGroupingTest.java"
            path.write_text(harness.replace("// METHODS", methods))
            subprocess.run(["java", "-ea", str(path)], check=True)
        self.assertIn("new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f)", POPUP)
        self.assertIn("lp.setMarginStart(dp(6))", POPUP)
        self.assertIn("TypedValue.COMPLEX_UNIT_SP", java_block(TILE, "void configureBottomPreviewTile("))
        self.assertIn("Gravity.START", java_block(TILE, "void configureBottomPreviewTile("))
