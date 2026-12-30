"""Owner-only announcement preview is UI, never an issuance or authorization bypass."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
ANNOUNCEMENT = (ROOT / 'app/exteraless/badges/NewYearAnnouncement.java').read_text()
DIALOGS = (ROOT / 'org/telegram/ui/DialogsActivity.java').read_text()
TABS = (ROOT / 'org/telegram/ui/MainTabsActivity.java').read_text()
SETTINGS = (ROOT / 'app/exteraless/settings/MateriallessSettingsActivity.java').read_text()

def test_owner_preview_is_presentation_only_and_account_bound():
    assert 'PREVIEW_OWNER = 5714769221L' in ANNOUNCEMENT
    assert 'boolean preview = owner == PREVIEW_OWNER' in ANNOUNCEMENT
    assert 'fragment.getCurrentAccount() == account' in ANNOUNCEMENT
    assert 'UserConfig.getInstance(account).getClientUserId() == owner' in ANNOUNCEMENT
    assert 'UserConfig.selectedAccount == account' in ANNOUNCEMENT
    assert '!SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter' in ANNOUNCEMENT
    assert 'preview ? "preview_fullscreen_2027_" : "seen_2027_"' in ANNOUNCEMENT
    assert 'preferences.getBoolean(key, false)' in ANNOUNCEMENT
    assert 'shown != null && shown.isShowing()' in ANNOUNCEMENT
    assert 'preview · no seal is issued' in ANNOUNCEMENT.lower()
    assert 'new SealCollectionActivity(owner)' in ANNOUNCEMENT
    assert 'claimNewYear' not in ANNOUNCEMENT and 'claimNewYearGrant' not in ANNOUNCEMENT
    assert 'setClientAccessDenied' not in ANNOUNCEMENT and 'new SupporterBadge(' not in ANNOUNCEMENT

def test_main_dialogs_and_tab_host_show_notice_not_other_pickers():
    show = java_block(DIALOGS, 'public void onBecomeFullyVisible()')
    assert 'isMainFolderList() && searchString == null && !searching' in show
    assert 'NewYearAnnouncement.maybeShow(this)' in show
    main = java_block(DIALOGS, 'private boolean isMainFolderList()')
    assert 'DIALOGS_TYPE_DEFAULT && !onlySelect && folderId == 0 && communityId == 0' in main
    tabs = java_block(TABS, 'private void maybeShowNewYearAnnouncement()')
    assert 'getCurrentVisibleFragment() == dialogsActivity' in tabs
    assert 'NewYearAnnouncement.maybeShow(this)' in tabs
    assert 'maybeShowNewYearAnnouncement()' in java_block(TABS, 'public void onBecomeFullyVisible()')

@pytest.mark.skipif(not shutil.which('javac') or not shutil.which('java'), reason='JDK required')
def test_real_and_preview_windows_share_dates_but_only_preview_opens_early(tmp_path):
    method = java_block(ANNOUNCEMENT, 'static boolean inWindow(')
    p = tmp_path / 'AnnouncementProbe.java'
    p.write_text('''
import java.time.*;
class AnnouncementProbe {
 static class NewYearGrant {
  static LocalDate FIRST_DAY=LocalDate.of(2026,12,31);
  static LocalDate LAST_DAY=LocalDate.of(2027,1,14);
 }
''' + method + '''
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args) {
   long start=Instant.parse("2026-12-31T00:00:00Z").toEpochMilli();
   long end=Instant.parse("2027-01-15T00:00:00Z").toEpochMilli();
   check(!inWindow(start-1,false)); check(inWindow(start-1,true));
   check(!inWindow(start-86400001,true)); check(inWindow(start-86400000,true));
   check(inWindow(start,false)); check(inWindow(end-1,false));
   check(!inWindow(end,false)); check(!inWindow(end,true));
 }
}
''')
    subprocess.run(['javac',str(p)],check=True)
    subprocess.run(['java','-cp',str(tmp_path),'AnnouncementProbe'],check=True)

def test_repeatable_preview_is_visible_only_to_owner_and_does_not_change_automatic_seen_state():
    gate = java_block(ANNOUNCEMENT, 'public static boolean canPreview(')
    assert 'getClientUserId() == PREVIEW_OWNER' in gate
    assert 'inWindow(System.currentTimeMillis(), true)' in gate
    show = java_block(ANNOUNCEMENT, 'public static void showPreview(')
    assert 'if (canPreview(fragment.getCurrentAccount())) show(fragment, true)' in show
    assert 'if (manualPreview && !preview) return;' in ANNOUNCEMENT
    assert 'if (!manualPreview && preferences.getBoolean(key, false)) return;' in ANNOUNCEMENT
    assert 'if (app.exteraless.badges.NewYearAnnouncement.canPreview(currentAccount))' in SETTINGS
    assert 'NewYearAnnouncement.showPreview(this)' in SETTINGS

def test_fullscreen_intro_is_same_entry_point_and_uses_native_art_and_confetti():
    show = java_block(ANNOUNCEMENT, 'private static void show(')
    assert 'IntroDialog intro = new IntroDialog(fragment, preview)' in show
    assert 'fragment.showDialog(intro' in show
    assert 'new SealCollectionActivity(owner)' in show
    intro = java_block(ANNOUNCEMENT, 'private static final class IntroDialog')
    assert 'android.R.style.Theme_Black_NoTitleBar' in intro
    assert 'window.setLayout(-1, -1)' in intro
    assert 'WindowCompat.setDecorFitsSystemWindows(window, false)' in intro
    assert 'WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout()' in intro
    assert 'scroll.setFillViewport(true)' in intro
    assert 'page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f))' in intro
    assert 'page.addView(footer, new LinearLayout.LayoutParams(-1, -2))' in intro
    assert 'footer.addView(gift,' in intro and 'footer.addView(close,' in intro
    assert 'screenHeightDp' in intro
    assert 'SupporterBadge.Kind.TREE' in intro and 'tree.setContinuousShowcase(true)' in intro
    assert 'new FireworksOverlay(context)' in intro and 'confetti.start(false)' in intro
    assert 'new SnowView(context, colors)' in intro
    assert 'new Button(context)' in intro
    assert 'if (!motion) return;' in java_block(intro, '@Override protected void onStart()')
    finish = java_block(intro, 'private void finish(')
    assert 'if (closing || !isShowing()) return;' in finish
    assert 'if (!motion || !MaterialMotion.enabled())' in finish
    assert 'openGift = giftSelected;' in finish
    assert 'if (isShowing() && !stopped)' in finish
    assert 'root.animate().alpha(0f)' in finish
    assert 'tree.animate().scaleX(.12f).scaleY(.12f).alpha(0f)' in finish
    stop = java_block(intro, '@Override protected void onStop()', after='@Override public void onBackPressed()')
    assert 'stopped = true;' in stop and 'removeEntrance();' in stop
    assert 'root.animate().cancel();' in stop and 'tree.animate().cancel();' in stop
    assert 'star.animate().cancel();' in stop and 'confetti.setVisibility(View.INVISIBLE)' in stop
    snow = java_block(ANNOUNCEMENT, 'private static final class SnowView')
    assert 'hasWindowFocus() && getWindowVisibility() == VISIBLE' in snow
    assert 'if (running) postInvalidateOnAnimation();' in snow
