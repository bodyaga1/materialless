"""Regression checks for retained custom rows and release notes (JDK only)."""
import shutil
import re
import subprocess
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"


@unittest.skipUnless(shutil.which("javac"), "JDK required")
class MateriallessUpdaterTests(unittest.TestCase):
    def run_java(self, name, source, *production_sources):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / f"{name}.java"
            path.write_text(source, encoding="utf-8")
            subprocess.run(
                ["javac", "-encoding", "UTF-8", "-d", directory,
                 *(str(p) for p in production_sources), str(path)], check=True
            )
            subprocess.run(["java", "-cp", directory, name], check=True)

    def test_custom_row_rebind_updates_size_without_detaching_content(self):
        source = (JAVA / "org/telegram/ui/Components/UniversalAdapter.java").read_text(encoding="utf-8")
        start = source.index("                FrameLayout frameLayout = (FrameLayout) holder.itemView;")
        end = source.index("                break;", start)
        binding = source[start:end]
        harness = (ROOT / "tests/updater/CustomRowBindingTest.java").read_text(encoding="utf-8")
        self.run_java("CustomRowBindingTest", harness.replace("// PRODUCTION_BINDING", binding))

    def test_release_changelog_selects_actual_versions(self):
        source = (ROOT / "tests/updater/ReleaseChangelogTest.java").read_text(encoding="utf-8")
        self.run_java("ReleaseChangelogTest", source,
                      JAVA / "app/exteraless/updater/ReleaseChangelog.java")

    def test_history_preserves_archive_labels_and_beta_identity(self):
        self.run_java("RevisionLabelTest", """
import app.exteraless.updater.ReleaseChangelog;
public class RevisionLabelTest {
    public static void main(String[] args) {
        var stable = ReleaseChangelog.revisions("## 1.9.3 v2\\n- Second\\n## 1.9.3 v1\\n- First");
        var beta = ReleaseChangelog.revisions("<!-- materialless-beta-head: 1.9.3-beta.13 -->\\n## 1.9.3 v13\\n- Beta note");
        if (!stable.get(0).label.equals("1.9.3 v2") || !stable.get(1).label.equals("1.9.3 v1")
                || !beta.get(0).label.equals("1.9.3-beta.13")
                || !ReleaseChangelog.isBeta("1.9.3-beta.13")
                || ReleaseChangelog.betaNumber("1.9.3-beta.13") != 13
                || !ReleaseChangelog.base("1.9.3-beta.13-closed.16").equals("1.9.3")
                || ReleaseChangelog.isBeta("1.9.3-beta.invalid")
                || ReleaseChangelog.betaNumber("1.9.3-beta.invalid") != 0
                || ReleaseChangelog.isBeta("1.9.3 v2")) {
            throw new AssertionError("Beta identity must remain distinct from stable revisions and malformed labels");
        }
    }
}
""", JAVA / "app/exteraless/updater/ReleaseChangelog.java")

    def test_centered_profile_keeps_portrait_clear_of_card_edge_and_actions(self):
        source = (JAVA / "app/exteraless/settingslist/ExpressiveProfile.java").read_text(encoding="utf-8")
        dimensions = re.findall(r"private static final int (?:CARD_TOP_GAP|CENTERED_\w+) = [^;]+;", source)
        methods = re.findall(r"public static (?:int|float) centered\w+\([^)]*\) \{[^}]*\}", source)
        geometry = "\n".join(dimensions + methods)
        self.run_java("CenteredProfileGeometryTest", """
public class CenteredProfileGeometryTest {
    static int dp(int value) { return value; }
    // GEOMETRY

    public static void main(String[] args) {
        int bar = 80;
        float inset = centeredPortraitTop(bar) - (bar + CARD_TOP_GAP);
        float titleGap = centeredTitleTop(bar) - centeredPortraitTop(bar) - centeredAvatarSize();
        // The Material row occupies 92dp, of which 74dp is the row and 8dp its top padding.
        float actionTop = bar + centeredHeaderHeight() + 92 - 74 + 8;
        float statusGap = actionTop - (centeredStatusTop(bar) + 20);
        if (inset < 16 || titleGap < 12 || statusGap < 16 || statusGap > 30) {
            throw new AssertionError("Unexpected profile card spacing");
        }
    }
}
""".replace("// GEOMETRY", geometry))

    def test_profile_gift_orbit_drag_transfers_impulse_and_stays_in_bounds(self):
        orbit = (JAVA / "org/telegram/ui/Stars/ProfileGiftOrbit.java").read_text(encoding="utf-8")
        self.run_java("ProfileGiftOrbitTest", orbit.replace("package org.telegram.ui.Stars;", "").replace("public final class ProfileGiftOrbit", "final class ProfileGiftOrbit") + """
public class ProfileGiftOrbitTest {
    public static void main(String[] args) {
        ProfileGiftOrbit.Body held = new ProfileGiftOrbit.Body();
        ProfileGiftOrbit.Body free = new ProfileGiftOrbit.Body();
        held.radius = free.radius = 20;
        held.advance(30, 50, 0);
        free.advance(65, 50, 0);
        held.vx = 400;
        ProfileGiftOrbit.collide(held, free, held);
        if (held.x != 30 || held.vx != 400 || free.x != 70 || free.vx <= 0) {
            throw new AssertionError("Dragging did not push the free gift");
        }
        free.x = 195;
        free.y = 2;
        free.vy = -60;
        free.contain(200, 15, 150);
        if (free.x != 180 || free.y != 35 || free.vx >= 0 || free.vy <= 0) {
            throw new AssertionError("Gift did not bounce off the edge");
        }
        for (int i = 0; i < 300; i++) free.advance(100, 75, .016f);
        if (Math.abs(free.x - 100) > 2 || Math.abs(free.y - 75) > 2) {
            throw new AssertionError("Released gift did not return to its orbit");
        }
    }
}
""")

    def test_release_notes_format_multiple_links(self):
        source = (JAVA / "app/exteraless/updater/UpdateSheet.java").read_text(encoding="utf-8")
        start = source.index("    public static CharSequence format(String text)")
        methods = source[start:source.rfind("}")]
        pattern_start = source.index("    private static final Pattern LINK =")
        pattern = source[pattern_start:source.index("\n", pattern_start)]
        harness = (ROOT / "tests/updater/ReleaseNotesFormatTest.java").read_text(encoding="utf-8")
        self.run_java("ReleaseNotesFormatTest", harness.replace("// PRODUCTION_FORMAT", pattern + "\n" + methods))

    def test_apk_selection_rejects_incompatible_architectures(self):
        source = (JAVA / "app/exteraless/updater/GitHubUpdater.java").read_text(encoding="utf-8")
        start = source.index("    private static JSONObject pickAsset(")
        end = source.index("    private static int[] version(", start)
        constants = "\n".join(re.findall(r"    private static final Pattern \w+ = .*;", source))
        harness = (ROOT / "tests/updater/ReleaseAssetsTest.java").read_text(encoding="utf-8")
        self.run_java("ReleaseAssetsTest", harness.replace("// PRODUCTION_SELECTION", constants + "\n" + source[start:end]))

    def test_cancel_download_before_install(self):
        source = (JAVA / "app/exteraless/updater/GitHubUpdater.java").read_text(encoding="utf-8")
        start = source.index("    public static void download(Activity activity,")
        end = source.index("    private static boolean install(", start)
        harness = (ROOT / "tests/updater/UpdaterDownloadTest.java").read_text(encoding="utf-8")
        from java_source import java_block
        self.run_java("UpdaterDownloadTest", harness.replace("// PRODUCTION_DOWNLOAD",
            java_block(source, "private static long updateByteLimit(") + "\n" + source[start:end]))

    def test_release_version_parser_ignores_invalid_numbers(self):
        source = (JAVA / "app/exteraless/updater/GitHubUpdater.java").read_text(encoding="utf-8")
        start = source.index("    private static int[] version(")
        end = source.index("    private static Integer compareVersion(", start)
        constant = re.search(r"    private static final Pattern VERSION = .*;", source).group()
        harness = (ROOT / "tests/updater/ReleaseVersionTest.java").read_text(encoding="utf-8")
        self.run_java("ReleaseVersionTest", harness.replace("// PRODUCTION_VERSION", constant + "\n" + source[start:end]))

    def test_settings_text_contrast_on_medium_tones(self):
        harness = (ROOT / "tests/updater/SettingsContrastTest.java").read_text(encoding="utf-8")
        for marker, name, path in (("PROFILE", "onProfile", "settingslist/ExpressiveSettings"),
                                   ("ABOUT", "onAbout", "settingslist/ExpressiveAbout"),
                                   ("UPDATE", "onUpdate", "settings/MateriallessUpdateActivity")):
            source = (JAVA / f"app/exteraless/{path}.java").read_text(encoding="utf-8")
            start = source.index("    private static int on(int color)")
            end = source.index("\n    private static ", start + 1)
            method = source[start:end].replace("int on(", f"int {name}(")
            harness = harness.replace(f"// {marker}_CONTRAST", method)
        self.run_java("SettingsContrastTest", harness)

    def test_shared_settings_links_open_their_rows(self):
        source = (JAVA / "tw/nekomimi/nekogram/helpers/SettingsHelper.java").read_text(encoding="utf-8")
        start = source.index("    private static final Set<String> EXTERALESS_SCREENS")
        end = source.index("    public static String linkPathFor(", start)
        screens = source[start:end]
        aliases_start = source.index("    static {")
        aliases_end = source.index("    private static final String HOST_MATERIALLESS", aliases_start)
        aliases = source[aliases_start:aliases_end]
        end = source.index("    private static String rowTitle(", end)
        routes = source[source.index("    public static String linkPathFor("):end]
        harness = (ROOT / "tests/updater/SettingsDeepLinkTest.java").read_text(encoding="utf-8")
        self.run_java("SettingsDeepLinkTest", harness.replace("// PRODUCTION_ALIASES", aliases)
                      .replace("// PRODUCTION_SCREENS", screens).replace("// PRODUCTION_ROUTES", routes))

    def test_in_app_notifications_keep_the_source_account(self):
        source = (JAVA / "app/exteraless/features/InAppNotifications.java").read_text(encoding="utf-8")
        handle = source[source.index("    private void handle("):source.index("    private boolean matchesFilters(")]
        actions = source[source.index("    private void runAction("):source.index("    private void vibrate(")]
        event = source[source.index("    public void didReceivedNotification("):source.index("    private void handle(")]
        harness = (ROOT / "tests/updater/NotificationAccountTest.java").read_text(encoding="utf-8")
        invoke_action = ("runAction(fragment, account, session, dialogId, message, action);"
                         if "int account, UserConfig.AccountSession session" in actions
                         else "runAction(fragment, account, dialogId, message, action);")
        self.run_java("NotificationAccountTest", harness.replace("// PRODUCTION_HANDLE", handle)
                      .replace("// PRODUCTION_ACTIONS", actions).replace("// PRODUCTION_EVENT", event)
                      .replace("// INVOKE_ACTION", invoke_action),
                      ROOT / "tests/updater/tw/nekomimi/nekogram/helpers/PasscodeHelper.java")

    def test_quick_sticker_hold_is_canceled_when_chat_closes(self):
        source = (JAVA / "app/exteraless/features/QuickStickers.java").read_text(encoding="utf-8")
        cancel = source[source.index("    /** Observe the complete chat gesture"):source.index("    // ----", source.index("    private static void cancelPending()"))]
        close = source[source.index("    public static void close()"):source.index("    private static void updateScroll(")]
        harness = (ROOT / "tests/updater/QuickStickerLifecycleTest.java").read_text(encoding="utf-8")
        touch = source[source.index("    private static final class Touch "):source.index("    /** Observe the complete chat gesture")]
        self.run_java("QuickStickerLifecycleTest", harness.replace("// PRODUCTION_CANCEL", cancel)
                      .replace("// PRODUCTION_CLOSE", close).replace("// PRODUCTION_TOUCH", touch))

    def test_settings_order_cancel_preserves_the_saved_order(self):
        from java_source import java_block
        source = (JAVA / "app/exteraless/settings/MaterialSettingsListActivity.java").read_text(encoding="utf-8")
        touch = java_block(source, "new View.OnTouchListener() {", after="handle.setOnTouchListener(")
        drag = "\n".join(java_block(source, signature) for signature in (
            "private boolean commitMove(", "private int slotTop(", "private void dragStart(",
            "private void dragMove(", "private void dragEnd("))
        harness = (ROOT / "tests/updater/SettingsOrderGestureTest.java").read_text(encoding="utf-8")
        self.run_java("SettingsOrderGestureTest", harness.replace("// PRODUCTION_TOUCH", touch).replace("// PRODUCTION_DRAG", drag))

    def test_monet_refresh_after_wallpaper_change_without_broadcast(self):
        source = (JAVA / 'tw/nekomimi/nekogram/helpers/MonetHelper.java').read_text(encoding='utf-8')
        cache = source[source.index('    public static void invalidateCache('):source.index('    private static boolean isAccentToken(')]
        refresh = source[source.index('    public static void refreshMonetThemeIfChanged('):source.rfind('}')]
        harness = (ROOT / 'tests/updater/MonetRefreshTest.java').read_text(encoding='utf-8')
        self.run_java('MonetRefreshTest', harness.replace('// PRODUCTION_MONET', (cache + refresh).replace('MonetHelper::resolveToken', 'MonetRefreshTest::resolveToken')))

    def test_material_player_rebind_and_queue_order(self):
        from java_source import java_block
        player = JAVA / 'app/exteraless/player'
        art = (player / 'PlayerArt.java').read_text(encoding='utf-8')
        queue = (player / 'PlayerQueueSheet.java').read_text(encoding='utf-8')
        media = (JAVA / 'org/telegram/messenger/MediaController.java').read_text(encoding='utf-8')
        cover = (player / 'CoverImage.java').read_text(encoding='utf-8')
        harness = (ROOT / 'tests/updater/MaterialPlayerTest.java').read_text(encoding='utf-8')
        art_methods = '\n'.join(java_block(art, signature) for signature in ('public static String key(', 'public static boolean isPlaying('))
        queue_methods = '\n'.join(java_block(queue, signature) for signature in (
            'private static boolean direct(', 'private MessageObject itemAt(', 'private boolean syncItems(',
            'private static MessageObject currentItem(', 'private int indexOfPlaying(',
            'private int playlistIndex(', 'private boolean moveItem(', 'private void onItemClick('))
        media_methods = '\n'.join(java_block(media, signature) for signature in (
            'private boolean isSamePlayingMessage(', 'public boolean isPlayingMessage('))
        cover_methods = '\n'.join(java_block(cover, signature) for signature in (
            'public void setMessage(', 'private void onBitmap('))
        self.run_java('MaterialPlayerTest', harness.replace('// ART', art_methods).replace('// QUEUE', queue_methods)
                      .replace('// MEDIA', media_methods).replace('// COVER', cover_methods))

    def test_material_player_late_results(self):
        from java_source import java_block
        player = JAVA / 'app/exteraless/player'
        source = (player / 'PlayerSheet.java').read_text(encoding='utf-8')
        lyrics = (player / 'Lyrics.java').read_text(encoding='utf-8')
        methods = '\n'.join(java_block(source, signature) for signature in (
            'private void loadLyrics(', 'private boolean replacesFileLyrics(', 'private void fetchLyrics(',
            'private void onSeed(', 'public void openEditor(', 'public void closeEditor('))
        mode = java_block(source, 'private void setLyricsMode(')
        mode = mode[mode.index('        if (lyricsMode'):mode.index('        if (lyricsAnimator')]
        harness = (ROOT / 'tests/updater/PlayerResultsTest.java').read_text(encoding='utf-8')
        self.run_java('PlayerResultsTest', harness.replace('// METHODS', methods).replace('// MODE', mode)
                      .replace('// LYRICS', java_block(lyrics, 'public final class Lyrics').replace('public final class Lyrics', 'static final class Lyrics')))

    def test_material_player_profile_saves(self):
        from java_source import java_block
        actions = (JAVA / 'app/exteraless/player/PlayerActions.java').read_text(encoding='utf-8')
        fields = actions[actions.index('    private static final HashSet'):actions.index('    private PlayerActions()')]
        methods = (fields + java_block(actions, 'public static boolean isProfileSavePending(')
                   + actions[actions.index('    public interface ResultCallback'):actions.index('    private static void refetch(')])
        harness = (ROOT / 'tests/updater/PlayerProfileTest.java').read_text(encoding='utf-8')
        self.run_java('PlayerProfileTest', harness.replace('// METHODS', methods))

    def test_input_plate_tracks_visible_lines_and_fading_buttons(self):
        from java_source import java_block
        plate = (JAVA / "app/exteraless/appearance/InputPlate.java").read_text(encoding="utf-8")
        enter = (JAVA / "org/telegram/ui/Components/ChatActivityEnterView.java").read_text(encoding="utf-8")
        for signature in ("private static void updatePlateTop(", "private static void adjustTopViewRoom("):
            method = java_block(plate, signature)
            self.assertIn("singleLineHeight(view, st, measured)", method)
        methods = [java_block(plate, "private static float pillTop("),
                   java_block(plate, "private static float scale("),
                   java_block(plate, "private static float rightX("),
                   java_block(enter, "public float getInputFieldTopOffset(")]
        for name in ("DIAM", "CENTER_DY", "TOP_BTN_GAP"):
            methods.append(next(line for line in plate.splitlines() if f"float {name} =" in line))
        harness = (ROOT / "tests/updater/InputPlateMotionTest.java").read_text(encoding="utf-8")
        self.run_java("InputPlateMotionTest", harness.replace("// GEOMETRY", "\n".join(methods)))

    def test_inline_bot_uses_composer_action_plate(self):
        from java_source import java_block
        enter = (JAVA / "org/telegram/ui/Components/ChatActivityEnterView.java").read_text(encoding="utf-8")
        container = enter[enter.index("sendButtonContainer = new FrameLayout(context)"):enter.index("sendButtonContainer.setClipChildren(false)")]
        dispatch = java_block(container, "protected void dispatchDraw(")
        self.assertIn("drawActionPlate(canvas, expandStickersButton, radius);", dispatch)
        self.assertIn("drawActionPlate(canvas, cancelBotButton, radius);", dispatch)
        self.assertIn("app.exteraless.appearance.InputPlate.sendCircleRadius(ChatActivityEnterView.this)", dispatch)

    def test_scroll_appearance_spring_and_entry_direction(self):
        source = (JAVA / "app/exteraless/appearance/ScrollMotion.java").read_text(encoding="utf-8")
        motion = source[source.index("public final class ScrollMotion"):].replace("public final class ScrollMotion", "static final class ScrollMotion", 1)
        harness = (ROOT / "tests/updater/ScrollAppearanceTest.java").read_text(encoding="utf-8")
        self.run_java("ScrollAppearanceTest", harness.replace("// PRODUCTION_MOTION", motion))

    def test_expressive_popup_style_preserves_custom_backgrounds_and_theme_colors(self):
        from java_source import java_block
        source = (JAVA / "org/telegram/ui/ActionBar/ActionBarMenuSubItem.java").read_text(encoding="utf-8")
        attach = java_block(source, "protected void onAttachedToWindow(")
        background = java_block(source, "public void updateBackground(")
        self.assertIn("getBackground() == appliedSelectorBackground", attach)
        self.assertIn("isExpressivePopup()", attach)
        self.assertIn("PressMorph.Surface.grouped", background)
        self.assertIn("morph.setStateLayerColor(selectorColor)", background)
        self.assertIn("morph.setStateLayerColor(selectorColor)", java_block(source, "public void setSelectorColor("))
        self.assertIn("Theme.createRadSelectorDrawable", background)

    def test_segmented_popup_keeps_backing_only_for_custom_content(self):
        from java_source import java_block
        source = (JAVA / "org/telegram/ui/ActionBar/ActionBarPopupWindow.java").read_text(encoding="utf-8")
        predicate = "\n".join(java_block(source, signature) for signature in (
            "public static boolean isMenuSpacer(", "public static boolean hasExpressiveSurface(",
            "public boolean hasExpressiveActions(", "public boolean hasOnlyExpressiveActions("))
        predicate = predicate.replace("app.exteraless.features.", "")
        swipeback = (JAVA / "org/telegram/ui/Components/PopupSwipeBackLayout.java").read_text(encoding="utf-8")
        nested = java_block(swipeback, "private static boolean hasSegmentedActions(").replace("android.widget.", "").replace("org.telegram.ui.ActionBar.", "").replace("ActionBarPopupWindow.GapView", "GapView")
        pivot = java_block(source, "static float anchorPivot(")
        harness = (ROOT / "tests/updater/PopupSurfaceTest.java").read_text(encoding="utf-8")
        overlay = (JAVA / "org/telegram/ui/ActionBar/SimpleActionBarMenuOverlay.java").read_text(encoding="utf-8")
        backing = "\n".join(java_block(overlay, signature) for signature in (
            "private float menuBackingAlpha(", "private float segmentedMenuFraction(", "private static float smooth("))
        self.run_java("PopupSurfaceTest", harness.replace("// PRODUCTION_PREDICATE", predicate).replace("// PRODUCTION_NESTED", nested).replace("// PRODUCTION_PIVOT", pivot).replace("// PRODUCTION_OVERLAY", backing))
        self.assertIn("glassAlpha *= menuBackingAlpha(m)", overlay)
        self.assertIn("glass.setAlpha((int) (255 * glassAlpha))", overlay)
        self.assertIn("glass == null && glassAlpha > 0f", overlay)
        draw = java_block(source[source.index("public boolean hasOnlyExpressiveActions("):], "protected void dispatchDraw(")
        # Bottom chat preview supplies its own tile/sheet backing; ordinary
        # custom popup content retains its existing nonsegmented backing.
        self.assertIn("if (!segmentedOnly && !bottomChatPreview) backgroundDrawable.draw(canvas)", draw)
        bottom = java_block(source, "public void setBottomChatPreview()")
        self.assertIn("bottomChatPreview = true", bottom)
        self.assertIn("setBackground(null)", bottom)
        self.assertIn("backgroundDrawable.setAlpha(segmentedOnly ? 0", draw)
        self.assertIn("hasExpressiveActions()", draw)
        row_draw = java_block(source, "protected boolean drawChild(Canvas canvas, View child, long drawingTime)")
        self.assertIn("drawExpressiveSurfaces && !hasExpressiveSurface(child)", row_draw)
        self.assertIn("canvas.drawRect", row_draw)
        reveal = java_block(source, "private void startExpressiveHeaderReveal(")
        for property in ("View.SCALE_X", "View.SCALE_Y", "View.ALPHA", "updateRevealPivot"):
            self.assertIn(property, reveal)
        position = java_block(source, "private void updateRevealPivot(")
        for property in ("setPivotX", "setPivotY", "getLocationOnScreen"):
            self.assertIn(property, position)

    def test_storage_and_save_headers_use_expressive_controls(self):
        from java_source import java_block
        source = (JAVA / "org/telegram/ui/ActionBar/SimpleActionBarDoneButton.java").read_text(encoding="utf-8")
        shape = java_block(source, "public Shape getShape(").replace("app.exteraless.features.", "")
        harness = """
public class SaveHeaderTest {
    enum Shape { ICON, TEXT }
    Shape shape = Shape.TEXT;
    CharSequence text;
    static class R { static class string { static final int Save = 1; } }
    static class LocaleController { static String getString(int id) { return "Speichern"; } }
    static class TextUtils { static boolean equals(CharSequence a, CharSequence b) { return java.util.Objects.equals(a, b); } }
    static class BuiltInFeatures {
        static boolean expressive;
        static boolean expressiveSettings() { return expressive; }
    }
    // PRODUCTION_SHAPE
    public static void main(String[] args) {
        SaveHeaderTest button = new SaveHeaderTest();
        button.text = "Speichern";
        if (button.getShape() != Shape.TEXT) throw new AssertionError("Classic Save");
        BuiltInFeatures.expressive = true;
        if (button.getShape() != Shape.ICON) throw new AssertionError("Localized Save checkmark");
        button.text = "Erstellen";
        if (button.getShape() != Shape.TEXT) throw new AssertionError("Other action label");
        button.shape = Shape.ICON;
        if (button.getShape() != Shape.ICON) throw new AssertionError("Explicit icon shape");
    }
}
"""
        self.run_java("SaveHeaderTest", harness.replace("// PRODUCTION_SHAPE", shape))
        self.assertIn("R.drawable.ic_ab_done", source)
        self.assertIn("view.setContentDescription(label)", source)
        self.assertIn("getShape() == Shape.ICON", source)
        storage = (JAVA / "org/telegram/ui/CacheControlActivity.java").read_text(encoding="utf-8")
        self.assertIn("setTitlesAlpha(expressiveHeader ? 1f : 0f)", storage)
        self.assertIn("setTitlesAlpha(expressiveHeader ? 1f : factor)", storage)
        self.assertIn("applyMaterialHeader(simpleActionBar, getResourceProvider())", storage)
        self.assertIn("simpleActionBar.showActionMode()", storage)
        self.assertIn("simpleActionBar.hideActionMode()", storage)

    def test_profile_dropdown_motion_clears_the_background_blur(self):
        source = (JAVA / "app/exteraless/appearance/ProfileDropdownMotion.java").read_text(encoding="utf-8")
        motion = source[source.index("public final class ProfileDropdownMotion"):].replace(
            "public final class ProfileDropdownMotion", "static final class ProfileDropdownMotion", 1).replace("@RequiresApi(31)", "")
        navigation = (JAVA / "org/telegram/ui/ActionBar/ActionBarLayout.java").read_text(encoding="utf-8")
        start = navigation.index("    private void applyProfileBackProgress(float progress)")
        end = navigation.index("    private void animateProfileBackEnd(", start)
        harness = (ROOT / "tests/updater/ProfileDropdownMotionTest.java").read_text(encoding="utf-8")
        self.run_java("ProfileDropdownMotionTest", harness.replace("// PRODUCTION_MOTION", motion)
                      .replace("// PRODUCTION_GESTURE", navigation[start:end]))

    def test_expressive_profile_content_restores_final_alpha_and_offset(self):
        source = (JAVA / "org/telegram/ui/ProfileActivity.java").read_text(encoding="utf-8")
        start = source.index("        if (expressiveProfile != null) {\n            float contentProgress")
        end = source.index("\n        int color;", start)
        motion = source[start:end]
        harness = (ROOT / "tests/updater/ProfileTransitionMotionTest.java").read_text(encoding="utf-8")
        self.run_java("ProfileTransitionMotionTest", harness.replace("// PRODUCTION_TRANSITION", motion))

    def test_message_motion_invalidates_parent_drawn_layers(self):
        from java_source import java_block
        source = (JAVA / "app/exteraless/features/MessageMotion.java").read_text(encoding="utf-8")
        invalidate = java_block(source, "private static void invalidateMessageLayers(")
        harness = (ROOT / "tests/updater/MessageMotionLayersTest.java").read_text(encoding="utf-8")
        self.run_java("MessageMotionLayersTest", harness.replace("// PRODUCTION_INVALIDATE", invalidate))
        self.assertIn("invalidateMessageLayers(view);", java_block(source, "private static void settle("))
        self.assertIn("a.addUpdateListener(animation -> invalidateMessageLayers(view))", java_block(source, "private static void play("))

    def test_motion_blur_frame_lifecycle(self):
        source = (JAVA / "app/exteraless/appearance/ScrollBlur.java").read_text(encoding="utf-8")
        blur = source[source.index("public final class ScrollBlur"):].replace("public final class ScrollBlur", "static final class ScrollBlur", 1)
        blur = blur.replace("@RequiresApi(31)", "")
        harness = (ROOT / "tests/updater/ScrollBlurLifecycleTest.java").read_text(encoding="utf-8")
        self.run_java("ScrollBlurLifecycleTest", harness.replace("// PRODUCTION_BLUR", blur))

    def test_chat_scroll_anchor_follows_dialog_moves(self):
        source = (JAVA / "org/telegram/ui/DialogsActivity.java").read_text(encoding="utf-8")
        start = source.index("        java.util.function.Function<DiffUtil.DiffResult, Runnable> captureScrollPosition")
        end = source.index("        Runnable updateListRunnable", start)
        harness = (ROOT / "tests/updater/DialogScrollAnchorTest.java").read_text(encoding="utf-8")
        self.run_java("DialogScrollAnchorTest", harness.replace("// PRODUCTION_CAPTURE", source[start:end]))

    def test_input_plate_respects_disabled_blur(self):
        source = (JAVA / "app/exteraless/appearance/InputPlate.java").read_text(encoding="utf-8")
        start = source.index("    public static void drawPlate(")
        draw = source[start:source.index("    // ----", start)]
        harness = (ROOT / "tests/updater/InputPlateBlurTest.java").read_text(encoding="utf-8")
        style = (JAVA / "app/exteraless/appearance/PlateStyle.java").read_text(encoding="utf-8")
        style = style[style.index('public final class PlateStyle'):].replace('public final class', 'static final class', 1)
        style = style[:style.index('    public static Drawable header(')] + style[style.index('    public PlateStyle('):]
        factory = source[source.index('    public static void setGlassFactory('):source.index('    /** Цвет поверхности')]
        from java_source import java_block
        supports = java_block(source, "public static boolean supports(")
        self.run_java("InputPlateBlurTest", harness.replace("// PRODUCTION_DRAW", style + factory + supports + draw))

    def test_anonymous_sticker_upload_does_not_mutate_cached_metadata(self):
        source = (JAVA / "app/exteraless/features/UnlinkedStickers.java").read_text(encoding="utf-8")
        start = source.index("    private static void copyAttributesWithoutPack(")
        attributes = source[start:source.index("    /**", start)]
        harness = (ROOT / "tests/updater/UnlinkedStickerCopyTest.java").read_text(encoding="utf-8")
        self.run_java("UnlinkedStickerCopyTest", harness.replace("// PRODUCTION_ATTRIBUTES", attributes))

    def test_anonymous_tgs_upload_does_not_overwrite_cached_file(self):
        source = (JAVA / "app/exteraless/features/UnlinkedStickers.java").read_text(encoding="utf-8")
        intercept = source[source.index("    public static boolean intercept("):source.index("    /**", source.index("    public static boolean intercept("))]
        clone = source[source.index("    private static TLRPC.TL_document cloneDocumentForUpload("):source.index("    private static void copySafeThumbs(")]
        start = source.index("    private static File compressTgs(")
        compress = source[start:source.index("    private static void stripRuntimePackHints(")]
        harness = (ROOT / "tests/updater/UnlinkedStickerFileTest.java").read_text(encoding="utf-8")
        self.run_java("UnlinkedStickerFileTest", harness.replace("// PRODUCTION_INTERCEPT", intercept)
                      .replace("// PRODUCTION_CLONE", clone).replace("// PRODUCTION_COMPRESS", compress))

    def test_dock_selection_updates_resume_after_rebuild(self):
        source = (JAVA / "app/exteraless/appearance/FloatingDockView.java").read_text(encoding="utf-8")
        start = source.index("    private void checkSelectionAsync()")
        selection = source[start:source.index("    // ----", start)]
        harness = (ROOT / "tests/updater/DockSelectionLifecycleTest.java").read_text(encoding="utf-8")
        self.run_java("DockSelectionLifecycleTest", harness.replace("// PRODUCTION_SELECTION", selection))

    def test_saved_messages_open_as_chat_above_the_dock(self):
        from java_source import java_block
        source = (JAVA / "org/telegram/ui/MainTabsActivity.java").read_text(encoding="utf-8")
        methods = "\n".join(java_block(source, signature) for signature in (
            "private java.util.List<String> dockPagerKeys(",
            "private void checkUi_fadeView(",
        ))
        dock = (JAVA / "app/exteraless/appearance/FloatingDockView.java").read_text(encoding="utf-8")
        path = java_block(dock, "case \"saved\":", "private void runAction(")
        self.assertIn('b.putLong("user_id", uc.getClientUserId());', path)
        self.assertIn('frag.presentFragment(new ChatActivity(b));', path)
        harness = (ROOT / "tests/updater/SavedDockTransitionTest.java").read_text(encoding="utf-8")
        self.run_java("SavedDockTransitionTest", harness.replace("// PRODUCTION_DOCK", methods)
                      .replace("app.exteraless.appearance.FloatingDockConfig.", "FloatingDockConfig."))

    def test_segmented_settings_background_without_legacy_decorator(self):
        from java_source import java_block
        source = (JAVA / "org/telegram/ui/Components/RecyclerListView.java").read_text(encoding="utf-8")
        methods = "\n".join(java_block(source, signature) for signature in (
            "public boolean hasSections(",
            "private boolean setSegmentedSectionRect(",
        ))
        harness = (ROOT / "tests/updater/SettingsSegmentBoundsTest.java").read_text(encoding="utf-8")
        self.run_java("SettingsSegmentBoundsTest", harness.replace("// PRODUCTION_BOUNDS", methods))

    def test_reset_text_animation_does_not_resume_an_old_frame_loop(self):
        source = (JAVA / "app/exteraless/textanimation/TextAnimationCore.java").read_text(encoding="utf-8")
        reset = source[source.index("    private void resetAnimationState("):source.index("    private void checkWordTriggers(")]
        cleanup = source[source.index("    private void cleanupView("):source.index("    public void captureSendTarget(")]
        loop = source[source.index("    private void startAnimationLoop("):source.index("    private boolean isSendClear(")]
        harness = (ROOT / "tests/updater/TextAnimationLifecycleTest.java").read_text(encoding="utf-8")
        self.run_java("TextAnimationLifecycleTest", harness.replace("// PRODUCTION_RESET", reset)
                      .replace("// PRODUCTION_CLEANUP", cleanup).replace("// PRODUCTION_LOOP", loop.replace("TextAnimationCore.this", "TextAnimationLifecycleTest.this")))

    def test_tilt_sensor_release_clears_registration_state(self):
        source = (JAVA / "app/exteraless/textanimation/TiltSensor.java").read_text(encoding="utf-8")
        release = source[source.index("    void release()"):source.rfind("}")]
        harness = (ROOT / "tests/updater/TiltSensorReleaseTest.java").read_text(encoding="utf-8")
        self.run_java("TiltSensorReleaseTest", harness.replace("// PRODUCTION_RELEASE", release))

    def test_double_tap_preview_animations_do_not_control_the_other_row(self):
        source = (JAVA / "app/exteraless/chats/DoubleTapCell.java").read_text(encoding="utf-8")
        fields = source[source.index("    private final ValueAnimator[] animator"):source.index("    private final FrameLayout preview;")]
        start = source.index('    @SuppressLint("Recycle")')
        methods = source[start:source.index("    @Override\n    public void invalidate()", start)]
        harness = (ROOT / "tests/updater/DoubleTapAnimationTest.java").read_text(encoding="utf-8")
        self.run_java("DoubleTapAnimationTest", harness.replace("// PRODUCTION_FIELDS", fields).replace("// PRODUCTION_ANIMATIONS", methods))

    def test_linked_emoji_ignores_overflowing_entity_ranges(self):
        source = (JAVA / "app/exteraless/chats/LinkedCustomEmoji.java").read_text(encoding="utf-8")
        start = source.index("    public static boolean parse(")
        parse = source[start:source.index("    public static ArrayList", start)]
        harness = (ROOT / "tests/updater/LinkedEmojiBoundsTest.java").read_text(encoding="utf-8")
        self.run_java("LinkedEmojiBoundsTest", harness.replace("// PRODUCTION_PARSE", parse))

    def test_dock_account_menu_respects_hidden_accounts(self):
        source = (JAVA / "app/exteraless/appearance/FloatingDockView.java").read_text(encoding="utf-8")
        start = source.index("    private List<Entry> accountEntries()")
        accounts = source[start:source.index("    private List<Entry> folderEntries(", start)]
        harness = (ROOT / "tests/updater/DockHiddenAccountsTest.java").read_text(encoding="utf-8")
        self.run_java("DockHiddenAccountsTest", harness.replace("// PRODUCTION_ACCOUNTS", accounts),
                      ROOT / "tests/updater/tw/nekomimi/nekogram/helpers/PasscodeHelper.java")

    def test_composer_actions_preserve_chat_context(self):
        source = (ROOT / "tests/updater/ComposerActionStateTest.java").read_text(encoding="utf-8")
        self.run_java("ComposerActionStateTest", source,
                      JAVA / "app/exteraless/components/ComposerActionState.java")

    def test_material_settings_search_wraps_labels_without_overlap(self):
        from java_source import java_block
        source = (JAVA / "org/telegram/ui/Cells/SettingsSearchCell.java").read_text(encoding="utf-8")
        measure = java_block(source, "protected void onMeasure(")
        binding = java_block(source, "private void setLocalSetting(")
        self.assertIn("setLocalSetting(true);", java_block(source, "public void setTextAndValueAndIcon("))
        self.assertIn("setLocalSetting(!faq);", java_block(source, "public void setTextAndValue("))
        harness = (ROOT / "tests/updater/SettingsSearchLayoutTest.java").read_text(encoding="utf-8")
        self.run_java("SettingsSearchLayoutTest", harness.replace("// PRODUCTION_MEASURE", measure)
                      .replace("// PRODUCTION_BINDING_POLICY", binding))

    def test_settings_search_resolves_resource_aliases(self):
        source = (JAVA / "tw/nekomimi/nekogram/helpers/SettingsHelper.java").read_text(encoding="utf-8")
        start = source.index("    private static String rowTitle(")
        end = source.index("    public interface Callback", start)
        harness = (ROOT / "tests/updater/SettingsSearchTest.java").read_text(encoding="utf-8")
        self.run_java("SettingsSearchTest", harness.replace("// PRODUCTION_TITLES", source[start:end]))

    def test_search_results_can_reopen_finished_settings(self):
        from java_source import java_block
        harness = (ROOT / "tests/updater/SettingsSearchNavigationTest.java").read_text(encoding="utf-8")
        fragment = (JAVA / "org/telegram/ui/ActionBar/BaseFragment.java").read_text(encoding="utf-8")
        start = fragment.index("    public void resetFragment()")
        end = fragment.index("    public void setResourceProvider(", start)
        harness = harness.replace("// PRODUCTION_RESET", fragment[start:end])
        harness = harness.replace("// PRODUCTION_ACCOUNT", "\n".join(java_block(fragment, sig) for sig in (
            "public void setCurrentAccount(int account)", "public int getCurrentAccount()",
        )))
        msl = (JAVA / "app/exteraless/settingslist/MslConfig.java").read_text(encoding="utf-8")
        harness = harness.replace("// MSL_KEYS", "\n".join(
            re.findall(r'public static final String (?:KEY_\w+|DEBLOAT_\w+) = "[^"]+";', msl)))
        for marker, name in (("DOCK", "FloatingDockSettingsActivity"), ("LIST", "MaterialSettingsListActivity")):
            source = (JAVA / f"app/exteraless/settings/{name}.java").read_text(encoding="utf-8")
            start = source.index("    public void addSearchResults(")
            end = source.index("\n    private ", start)
            method = source[start:end].replace("tw.nekomimi.nekogram.helpers.SettingsSearchResult", "SettingsSearchResult")
            method = method.replace("tw.nekomimi.nekogram.helpers.SettingsHelper.Callback", "Callback")
            method = method.replace("org.telegram.ui.LaunchActivity", "LaunchActivity")
            method = method.replace("app.exteraless.appearance.FloatingDockStudio", "FloatingDockStudio")
            harness = harness.replace(f"// PRODUCTION_{marker}", method)
            if marker == "DOCK":
                harness = harness.replace("// DOCK_LIFECYCLE_PRODUCTION", "\n".join(java_block(source, sig) for sig in (
                    "public FloatingDockSettingsActivity()",
                    "public FloatingDockSettingsActivity(int page)",
                    "public FloatingDockSettingsActivity(int page, String key)",
                    "public void onResume()",
                )))
            else:
                lifecycle = java_block(source, "public void onResume()")
                if "private MaterialSettingsListActivity(int account, int rowType, String rowKey)" in source:
                    lifecycle = "\n".join(re.findall(r"private (?:int|String) pendingSearchRow\w+[^;]*;", source)) + "\n" + "\n".join(
                        java_block(source, sig) for sig in ("public MaterialSettingsListActivity()", "public MaterialSettingsListActivity(int account)",
                           "private MaterialSettingsListActivity(int account, int rowType, String rowKey)")) + "\n" + lifecycle
                harness = harness.replace("// MSL_LIFECYCLE_PRODUCTION", lifecycle)
        self.run_java("SettingsSearchNavigationTest", harness)

    def test_section_animation_header_is_hosted_outside_the_scroll_view(self):
        from java_source import java_block
        source = (JAVA / "app/exteraless/settings/SectionAnimationSettingsActivity.java").read_text(encoding="utf-8")
        create = java_block(source, "public View createView(")
        self.assertIn("FrameLayout root = new FrameLayout(context);", create)
        self.assertIn("root.addView(scroll,", create)
        self.assertIn("scroll.addView(content,", create)
        self.assertIn("applyStandaloneSettingsHeader(scroll);", create)
        self.assertIn("return fragmentView = root;", create)

    def test_unified_settings_keep_routes_and_preferences(self):
        from java_source import java_block
        source = (JAVA / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text(encoding="utf-8")
        base = (JAVA / "tw/nekomimi/nekogram/settings/BaseNekoSettingsActivity.java").read_text(encoding="utf-8")
        start = source.index("    public static final int PAGE_MAIN")
        end = source.index("    private void changePlate(", start)
        rows = source[start:end]
        if "private static final String[][] LEGACY_MAIN_ROW_GROUPS" in source:
            # Exercise the actual shared search-offset remap with the real conditionally built rows.
            search_start = source.index("    private static final String[][] LEGACY_MAIN_ROW_GROUPS")
            search_end = source.index("    /** Resolve before presentation", search_start)
            rows += source[search_start:search_end]
        rows += java_block(source, "public static MateriallessSettingsActivity forRow(")
        rows += "\n" + java_block(source, "public String getSearchRowTitle(")
        for name in ("private static String musicPlayerStyleTitle(", "private static String[] musicPlayerStyleNames(",
                     "private void showInterfaceChoice(", "private void chooseMusicPlayerStyle(", "private void chooseCardSize(",
                     "private void chooseScrollBlurStrength(", "private void choosePlateStyle(", "private void chooseSplashSpeed(",
                     "private static String longRoundMinuteLabel(", "private String[] localRoundVideoShapeNames(",
                     "private static String[] roundRecorderStyleNames(", "private void chooseRoundRecorderStyle("):
            rows += java_block(source, name)
        rows = rows.replace("getParentLayout()", "layout()")
        harness = (ROOT / "tests/updater/SettingsNavigationTest.java").read_text(encoding="utf-8")
        harness = harness.replace("// PRODUCTION_RESOLVE_KEY", java_block(base, "protected String resolveRowKey("))
        harness = harness.replace("// PRODUCTION_SEARCH_ROWS", base[base.index("    protected static final class CollapsibleGroup"):
                                                                   base.index("    public int getSearchGuid()")])
        with tempfile.TemporaryDirectory() as directory:
            folder = Path(directory)
            stubs = {
                "org/telegram/messenger/R.java": "package org.telegram.messenger;public class R {public static class drawable {"
                    + "".join(f"public static final int {name}=1;" for name in sorted(set(re.findall(r"R\.drawable\.(\w+)", rows))))
                    + "}public static class string {" + "".join(f"public static final int {name}=1;" for name in sorted(set(re.findall(r"R\.string\.(\w+)", rows)))) + "}}",
                "org/telegram/messenger/LocaleController.java": 'package org.telegram.messenger;public class LocaleController {public static String getString(int i){return "Badges";}}',
                "org/telegram/messenger/UserConfig.java": "package org.telegram.messenger;public class UserConfig {public static int MAX_ACCOUNT_COUNT=1;public static UserConfig getInstance(int a){return new UserConfig();}public boolean isClientActivated(){return false;}public Object getCurrentUser(){return new Object();}public long getClientUserId(){return 1;}public static boolean isValidAccount(int account){return false;}}",
                "org/telegram/messenger/NotificationCenter.java": "package org.telegram.messenger;public class NotificationCenter {public static int localFolderIconsChanged=1;public static NotificationCenter getInstance(int a){return new NotificationCenter();}public void postNotificationName(int id){}}",
                "org/telegram/messenger/MediaDataController.java": "package org.telegram.messenger;public class MediaDataController {public static MediaDataController getInstance(int a){return new MediaDataController();}public void buildShortcuts(){}}",
                "android/os/Build.java": 'package android.os;public class Build {public static final class VERSION {public static int SDK_INT=37;}public static String MANUFACTURER="Nothing";}',
                "app/exteraless/badges/NewYearAnnouncement.java": "package app.exteraless.badges;public class NewYearAnnouncement {public static boolean canPreview(int account){return false;}public static void showPreview(Object fragment){throw new AssertionError(\"Non-owner preview\");}}",
                "app/exteraless/settingslist/ExpressiveChoiceSheet.java": """
package app.exteraless.settingslist;
import java.util.function.IntConsumer;
public class ExpressiveChoiceSheet {
    public record Choice(String[] options, int selected, IntConsumer click) {}
    public static Choice create(Object context, Object provider, CharSequence title, String[] names, int selected, IntConsumer onChoice) {
        return new Choice(names, selected, onChoice);
    }
}
""",
                "org/telegram/ui/Components/AlertsCreator.java": """
package org.telegram.ui.Components;
public class AlertsCreator {
    public interface Click { void select(Object dialog, int index); }
    public record Choice(String[] options, String title, int selected, Click click) {}
    public static Choice createSingleChoiceDialog(Object activity, String[] options, String title, int selected, Click click) {
        return new Choice(options, title, selected, click);
    }
}
""",
            }
            stubs["app/exteraless/settingslist/SettingsSectionStyle.java"] = (
                JAVA / "app/exteraless/settingslist/SettingsSectionStyle.java").read_text(encoding="utf-8")
            # The real manager is outside this account-free JDK harness.
            rows = rows.replace("new app.exteraless.plugins.ui.PluginsActivity()", "new PluginManager()")
            rows = rows.replace("new app.exteraless.onboarding.MateriallessOnboardingActivity(true)", "new SetupWizard(true)")
            rows = rows.replace("app.exteraless.appearance.FloatingDockStudio", "FloatingDockStudio")
            rows = rows.replace("app.exteraless.appearance.HeaderStylePicker", "HeaderStylePicker")
            for picker in ("SurfaceControlsPicker", "SurfaceStylePicker", "ChatCardStylePicker"):
                rows = rows.replace("app.exteraless.appearance." + picker, picker)
            rows = rows.replace("app.exteraless.appearance.LaunchAnimationPicker", "LaunchAnimationPicker")
            rows = rows.replace("app.exteraless.appearance.MaterialMotion", "MaterialMotion")
            rows = rows.replace("app.exteraless.camera.LongRoundConfig", "LongRoundConfig")
            rows = rows.replace("app.exteraless.camera.LocalRoundVideoShape", "LocalRoundVideoShape")
            rows = rows.replace("app.exteraless.notifications.LiveUpdates", "LiveUpdates")
            rows = rows.replace("app.exteraless.badges.SupporterSheet", "SupporterSheet")
            rows = rows.replace("app.exteraless.badges.SealCollectionActivity", "SealCollectionActivity")
            harness = harness.replace("static class Fragment {", "static class PluginManager extends Fragment {}\n    static class Fragment {")
            harness = harness.replace("instanceof app.exteraless.plugins.ui.PluginsActivity", "instanceof PluginManager")
            rows = rows.replace("R.drawable", "org.telegram.messenger.R.drawable").replace("NotificationCenter.", "org.telegram.messenger.NotificationCenter.")
            files = []
            for name, content in stubs.items():
                path = folder / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(content, encoding="utf-8")
                files.append(path)
            self.run_java("SettingsNavigationTest", harness.replace("// PRODUCTION_ROWS", rows),
                          JAVA / "app/exteraless/camera/RoundRecorderStyle.java", *files)

    def test_about_identity_and_layout_follow_expressive_setting(self):
        from java_source import java_block
        source = (JAVA / "app/exteraless/settings/MateriallessAboutActivity.java").read_text(encoding="utf-8")
        start = source.index("        if (BuiltInFeatures.expressiveSettings())")
        end = source.index("        listView =", start)
        methods = "\n".join(java_block(source, signature) for signature in (
            "private void fillItems(", "private FrameLayout createStatsCard(", "private void refreshStatsCard("
        ))
        harness = (ROOT / "tests/updater/AboutModeTest.java").read_text(encoding="utf-8")
        self.run_java("AboutModeTest", harness.replace("// PRODUCTION_MODE", source[start:end])
                      .replace("// PRODUCTION_ITEMS", methods))


if __name__ == "__main__":
    unittest.main()
