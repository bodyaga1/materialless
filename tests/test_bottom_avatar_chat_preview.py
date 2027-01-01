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
        self.assertIn("MaterialMotion.duration(560)", expand)
        self.assertIn("MaterialMotion.easing(CubicBezierInterpolator.EASE_BOTH)", expand)
        self.assertIn("live.isLaidOut() ? live.getTop() : lp.topMargin", expand)
        self.assertIn("animateInsets ? 0 : Math.min(top, Math.max(0, statusInset - owner.getPaddingTop()))", expand)
        self.assertIn("owner.getHeight() - owner.getPaddingTop() - finalBottomPadding - targetTop", expand)
        self.assertIn("bottomPreviewExpandProgress = 0f;", expand)
        self.assertIn(".30f * (1f - bottomPreviewExpandProgress)", LAYOUT)
        self.assertIn("menu.setAlpha(1f - f)", expand)
        self.assertIn("previewBackgroundDrawable.setAlpha(Math.round(dim * (1f - f)))", expand)
        self.assertGreater(expand.index("AndroidUtilities.removeFromParent(menu)"), expand.index("public void onAnimationEnd("))
        self.assertGreater(expand.index("fragment.setInPreviewMode(false)"), expand.index("public void onAnimationEnd("))
        self.assertIn("bottomPreviewExpandAnimator.end()", java_block(LAYOUT, "private void endPreviewExpandAnimation()"))
        self.assertIn("bottomPreview && routeMotionEnabled", java_block(LAYOUT, "public void expandPreviewFragment()"))

    @unittest.skipUnless(shutil.which("java"), "JDK required")
    def test_bottom_preview_insets_and_message_baseline_share_the_reveal_clock(self):
        method = java_block(LAYOUT, "private static int interpolatePreviewInset(")
        harness = """
class PreviewInsetProbe {
    // METHOD
    static float lerp(float a, float b, float t) { return a + (b-a)*t; }
    public static void main(String[] args) {
        for (int height : new int[]{700, 1200, 2354}) {
            for (int nav : new int[]{0, 24, 48, 96}) {
                for (int status : new int[]{0, 24, 54}) {
                    for (int tabs : new int[]{0, 64}) {
                        int finalPad = tabs == 0 ? 0 : nav + tabs;
                        int oldPad = Math.max(nav, finalPad);
                        int top = status + 90, previewHeight = height / 3;
                        int targetHeight = height - finalPad;
                        int previousBaseline = -1;
                        for (int i=0; i<=100; i++) {
                            float f = i / 100f;
                            int pad = interpolatePreviewInset(oldPad, finalPad, f);
                            int inset = Math.max(0, nav - pad);
                            int bottom = Math.round(lerp(top, 0, f))
                                         + Math.round(lerp(previewHeight, targetHeight, f));
                            int headerTop = Math.round(lerp(top,0,f)) + Math.round(lerp(0,status,f));
                            assert Math.abs(headerTop - Math.round(lerp(top,status,f))) <= 1;
                            int baseline = bottom - inset - Math.round(56*f);
                            if (previousBaseline >= 0) {
                                assert baseline >= previousBaseline;
                                assert baseline - previousBaseline <= height / 100 + 3;
                            }
                            previousBaseline = baseline;
                            if (i==100) {
                                // Full-screen semantic commit removes the outer status
                                // margin, transfers that space inside the chat, and
                                // must keep the same composer/message baseline.
                                int fullBaseline = height-finalPad-Math.max(0,nav-finalPad)-56;
                                assert baseline == fullBaseline;
                                assert pad == finalPad;
                            }
                        }
                    }
                }
            }
        }
    }
}
"""
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "PreviewInsetProbe.java"
            path.write_text(harness.replace("// METHOD", method))
            subprocess.run(["java", "-ea", str(path)], check=True)
        expand = java_block(LAYOUT, "private void animateBottomPreviewExpansion()")
        self.assertIn("owner.setBottomPreviewInsetsProgress(0f)", expand)
        self.assertIn("owner.setBottomPreviewInsetsProgress(f)", expand)
        self.assertIn("owner.setShouldHandleBottomInsets(EdgeToEdgeSupportMode.NONE)", expand)
        self.assertEqual(expand.count("owner.setBottomPreviewInsetsProgress(-1f)"), 2)
        dispatch = java_block(LAYOUT, "private void dispatchApplyWindowInsetsInternal(")
        self.assertIn("insets.inset(animatedConsumedLeft, 0, animatedConsumedRight, animatedPadding)", dispatch)
        apply = java_block(CHAT, "private WindowInsetsCompat onApplyWindowInsets(")
        self.assertIn("if (bottomPreviewChromeExpanding)", apply)
        self.assertIn("windowInsetsStateHolder.setInsetsWithoutAnimation(insets)", apply)
        self.assertIn("windowInsetsStateHolder.setInsets(insets)", apply)

    def test_real_chrome_progress_is_read_only_until_semantic_commit(self):
        expand = java_block(LAYOUT, "private void animateBottomPreviewExpansion()")
        self.assertIn("expandingChat.beginBottomPreviewChromeExpansion()", expand)
        self.assertIn("expandingChat.setBottomPreviewChromeProgress(f)", expand)
        self.assertGreater(expand.index("fragment.setInPreviewMode(false)"), expand.index("public void onAnimationEnd("))
        self.assertGreater(expand.index("expandingChat.finishBottomPreviewChromeExpansion()"), expand.index("fragment.setInPreviewMode(false)"))
        begin = java_block(CHAT, "public void beginBottomPreviewChromeExpansion()")
        self.assertIn("updateBottomOverlay(false)", begin)
        self.assertIn("setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS)", begin)
        self.assertNotIn("setInPreviewMode(false)", begin)
        update = java_block(CHAT, "public void setBottomPreviewChromeProgress(")
        self.assertIn("chatInputViewsContainer.setAlpha(bottomPreviewChromeProgress)", update)
        self.assertIn("chatInputViewsContainer.setTranslationY(dp(32) * (1f - bottomPreviewChromeProgress))", update)
        self.assertIn("checkUi_inputIslandHeight()", update)
        self.assertIn("bottomPreviewInitialInputTarget : bottomPreviewInitialInputHeight", java_block(CHAT, "private float calculateInputIslandHeight("))
        overlay = java_block(CHAT, "public void updateBottomOverlay(boolean animated)")
        self.assertIn("if (inPreviewMode && !bottomPreviewChromeExpanding)", overlay)
        self.assertIn("if (chatActivityEnterView.isEditingMessage() && !bottomPreviewChromeExpanding)", overlay)
        self.assertNotIn("markDialogAsRead", overlay)
        self.assertNotIn("setOpenedDialogId", overlay)
        self.assertIn("if (bottomPreviewExpandAnimator != null) return true;", LAYOUT)
        cancel = java_block(LAYOUT, "private void cancelBottomPreviewExpansion()")
        self.assertLess(cancel.index("bottomPreviewExpandAnimator = null"), cancel.index("cancelled.cancel()"))
        self.assertIn("expandingChat.cancelBottomPreviewChromeExpansion()", expand)
        self.assertIn("cancelBottomPreviewExpansion()", java_block(LAYOUT, "protected void onDetachedFromWindow()"))
        self.assertIn("cancelBottomPreviewChromeExpansion();", java_block(CHAT, "public void onFragmentDestroy()"))
        header = (UI / "ActionBar/ActionBar.java").read_text()
        self.assertIn("backButtonImageView.setAlpha(factor)", java_block(header, "public void setBottomPreviewChromeProgress("))
        self.assertIn("menu.setAlpha(factor)", java_block(header, "public void setBottomPreviewChromeProgress("))
        self.assertIn("(s + gapL) * previewChromeFactor()", java_block(header, "public float getTitlePlateVisibleLeft()"))
        self.assertIn("float alpha = separateAlpha[i] * previewChromeFactor()", header)

    @unittest.skipUnless(shutil.which("java"), "JDK required")
    def test_real_native_chrome_progress_and_cancel_are_reversible(self):
        methods = "\n".join(java_block(CHAT, signature) for signature in (
            "public void beginBottomPreviewChromeExpansion()", "public void setBottomPreviewChromeProgress(",
            "public void finishBottomPreviewChromeExpansion()", "public void cancelBottomPreviewChromeExpansion()",
            "private int bottomPreviewAvatarRightMargin(", "public void setBottomPreviewStatusInset(",
        ))
        harness = """
class PreviewChromeProbe {
    static class Utilities {static float clamp01(float x){return Math.max(0, Math.min(1,x));}}
    static int dp(float x){return Math.round(x);}
    static float lerp(float a,float b,float t){return a+(b-a)*t;}
    static class View {
        static final int IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS=4, VISIBLE=0, GONE=8;
        int access=2,visibility;float alpha=1,translationY;int layouts;
        void setImportantForAccessibility(int a){access=a;} int getImportantForAccessibility(){return access;}
        void setAlpha(float a){alpha=a;} void setTranslationY(float y){translationY=y;}
        void setVisibility(int v){visibility=v;} void requestLayout(){layouts++;}
    }
    static class ViewGroup {static class MarginLayoutParams{int leftMargin=0,rightMargin=9;}}
    static class Avatar extends View {ViewGroup.MarginLayoutParams lp=new ViewGroup.MarginLayoutParams();Object getLayoutParams(){return lp;} int status=-1; boolean occupy; void setOccupyStatusBar(boolean q){occupy=q;} void setBottomPreviewStatusInset(int inset){status=inset;}}
    static class BackDrawable{BackDrawable(boolean arg){}}
    static class ActionBar extends View {
        float reveal=-1;View menu=new View();Object back;
        int status=-1; boolean occupy; void setOccupyStatusBar(boolean q){occupy=q;} void setBottomPreviewStatusInset(int inset){status=inset;}
        void setBottomPreviewChromeProgress(float f){reveal=f;}
        void setBackButtonDrawable(Object d){back=d;}
        View createMenu(){return menu;}
    }
    static class Controller {int calls;void setViewVisible(int a,boolean b,boolean c){assert !b&&!c;calls++;}}
    static final int MESSAGE_INPUT_CONTAINER=1,BOTTOM_OVERLAY_CHAT_CONTAINER=2,BOTTOM_OVERLAY_TEXT_CONTAINER=3,
        MESSAGE_SEARCH_CONTAINER=4,MESSAGE_ACTION_CONTAINER=5;
    Controller bottomViewsVisibilityController=new Controller();
    boolean preview=true,bottomPreviewChromeExpanding;
    float bottomPreviewChromeProgress,inputIslandHeightCurrent=5,inputIslandHeightTarget=7;
    float bottomPreviewInitialInputHeight,bottomPreviewInitialInputTarget;
    int bottomPreviewInitialAvatarLeft,bottomPreviewInitialAvatarRight,bottomPreviewHeaderAccessibility,bottomPreviewInputAccessibility;
    ActionBar actionBar=new ActionBar(); Avatar avatarContainer=new Avatar();
    View chatInputViewsContainer=new View(),headerItem=new View(),attachItem=new View();
    int prepared,hidden,paddings;
    boolean isBottomAvatarPreview(){return preview;} boolean isInPreviewMode(){return preview;}
    void checkUi_inputIslandHeight(){paddings++;}
    void updateBottomOverlay(boolean animated){assert !animated;if(bottomPreviewChromeExpanding)prepared++;else hidden++;}
    // METHODS
    static void near(float a,float b){if(Math.abs(a-b)>.001f)throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        var p=new PreviewChromeProbe();p.beginBottomPreviewChromeExpansion();
        assert p.preview && p.bottomPreviewChromeExpanding && p.prepared==1;
        assert p.actionBar.access==4 && p.chatInputViewsContainer.access==4 && p.actionBar.back!=null;
        near(p.chatInputViewsContainer.alpha,0);near(p.chatInputViewsContainer.translationY,32);
        p.beginBottomPreviewChromeExpansion();assert p.prepared==1;
        for(int i=0;i<=100;i++){
            float f=i/100f;p.setBottomPreviewChromeProgress(f);p.setBottomPreviewStatusInset(Math.round(54*f));
            assert p.actionBar.status==Math.round(54*f)&&p.avatarContainer.status==Math.round(54*f);
            assert p.preview;near(p.chatInputViewsContainer.alpha,f);
            near(p.chatInputViewsContainer.translationY,32*(1-f));near(p.actionBar.reveal,f);
            near(p.avatarContainer.lp.leftMargin,Math.round(52*f));
            near(p.bottomPreviewAvatarRightMargin(0),Math.round(9*(1-f)));
        }
        p.preview=false;p.finishBottomPreviewChromeExpansion();
        assert !p.bottomPreviewChromeExpanding && p.actionBar.access==2 && p.chatInputViewsContainer.access==2;
        near(p.chatInputViewsContainer.alpha,1);near(p.chatInputViewsContainer.translationY,0);near(p.actionBar.reveal,-1);
        assert p.actionBar.status==-1&&p.avatarContainer.status==-1&&p.actionBar.occupy&&p.avatarContainer.occupy;
        p=new PreviewChromeProbe();p.beginBottomPreviewChromeExpansion();p.setBottomPreviewChromeProgress(.4f);p.setBottomPreviewStatusInset(22);
        p.cancelBottomPreviewChromeExpansion();assert p.preview&&!p.bottomPreviewChromeExpanding;
        assert p.actionBar.back==null&&p.actionBar.menu.visibility==8&&p.headerItem.alpha==0;
        assert p.actionBar.status==-1&&p.avatarContainer.status==-1&&!p.actionBar.occupy&&!p.avatarContainer.occupy;
        assert p.avatarContainer.lp.leftMargin==0&&p.avatarContainer.lp.rightMargin==9;
        assert p.bottomViewsVisibilityController.calls==5&&p.hidden==1&&p.actionBar.access==2;
        p.cancelBottomPreviewChromeExpansion();assert p.hidden==1;
    }
}
"""
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "PreviewChromeProbe.java"
            path.write_text(harness.replace("// METHODS", methods))
            subprocess.run(["java", "-ea", str(path)], check=True)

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
