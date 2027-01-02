"""Saved Messages stays a real search/sidebar header with iOS appearance enabled."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
CHAT = (ROOT / "ChatActivity.java").read_text()
BAR = (ROOT / "ActionBar/ActionBar.java").read_text()


def test_saved_header_uses_native_actions_and_paired_surface():
    assert "final boolean iosHeaderLayout = avatarContainer.hasSeparatedCenteredHeader() || useSavedHeaderActions();" in CHAT
    assert "actionBar.setGroupChatHeaderActions(useSavedHeaderActions());" in CHAT
    assert "showSearchAsIcon = useSavedHeaderActions() || showSearchAsIcon && !isTitleCentered();" in CHAT
    assert "headerItem.setForceHidden(isTitleCentered() && avatarContainer.hasVisibleAvatar());" in CHAT
    assert "groupChatHeaderActions || app.exteraless.features.BuiltInFeatures.groupHeaderButtons()" in BAR
    assert "headerButtonPills.add(cx, radius, dp(23), alpha, separatePress[i], separateGlyphs[i], separateReserved[i])" in BAR
    assert "headerButtonPills.draw(canvas, (t + b) / 2f, 1f, resourcesProvider);" in BAR
    assert "setAlignChatMenuToEdge(getDialogId() == getUserConfig().getClientUserId());" in CHAT
    assert "pillRight" in java_block(BAR, "protected void onLayout(boolean changed, int left, int top, int right, int bottom)")
    assert "chat_menu_topics_panel, R.drawable.menu_sidebar_right" in java_block(CHAT, "private void createTopicsPanelItem(")
    assert "isTopicsSidebarEnabled() && !isTitleCentered() && !searchItemVisible" in java_block(CHAT, "private void updateTopicsPanelItem()")
    assert "updateHeaderItemCollapsed(visible);" in CHAT
    actions = java_block(CHAT, "public void onItemClick(final int id)", after="actionBar.setActionBarMenuOnItemClick")
    assert 'openSearchWithText(isSupportedTags() ? "" : null);' in actions
    assert "id == chat_menu_topics_panel" in actions and "openTopicsPanel();" in actions
    assert "id == view_as_topics" in actions and "setSavedViewAs(true)" in actions
    assert "avatarContainer.openProfile(false, true, true)" in actions
    assert "openTopicsPanel" not in java_block(CHAT, "private boolean useSavedHeaderActions()")
    assert "if (parentFragment.useSavedHeaderActions())" in java_block(CHAT, "private boolean canShowCenteredTitle(")


def test_saved_style_gate_real_entry_predicate(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    gate = java_block(CHAT, "private boolean useSavedHeaderActions()").replace("app.exteraless.appearance.", "").replace("app.exteraless.features.", "")
    sidebar = java_block(CHAT, "private boolean isSavedMessagesSidebar()")
    source = tmp_path / "SavedHeaderProbe.java"
    source.write_text("""
class SavedHeaderProbe {
    static final int MODE_DEFAULT=0, MODE_SAVED=3;
    static class AppearanceConfig {static boolean ios=true; static boolean iosChatHeader(){return ios;}}
    static class BuiltInFeatures {static boolean nativeHeader;static boolean originalTelegramHeaders(){return nativeHeader;}}
    static class Config {long getClientUserId(){return 100;}}
    Config getUserConfig(){return new Config();}
    int chatMode=0, startLoadFromDate=0; long threadMessageId=0, dialog_id=100;
    boolean report=false, isInsideContainer=false, inPreviewMode=false, inBubbleMode=false;
    boolean isReport(){return report;}
""" + sidebar + gate + """
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        for(int mask=0;mask<256;mask++) {
            SavedHeaderProbe p=new SavedHeaderProbe();
            AppearanceConfig.ios=(mask&1)==0;
            p.chatMode=(mask&2)==0?MODE_DEFAULT:MODE_SAVED;
            p.threadMessageId=(mask&4)==0?0:123;
            p.dialog_id=(mask&8)==0?100:101;
            p.startLoadFromDate=(mask&16)==0?0:90;
            p.report=(mask&32)!=0;
            p.isInsideContainer=(mask&64)!=0;
            p.inPreviewMode=(mask&128)!=0;
            check(p.useSavedHeaderActions()==(mask==0));
            BuiltInFeatures.nativeHeader=true;check(p.useSavedHeaderActions()==(mask==0));BuiltInFeatures.nativeHeader=false;
            p.inBubbleMode=true;
            check(!p.useSavedHeaderActions());
        }
    }
}
""")
    subprocess.run([javac,"-d",str(tmp_path),str(source)],check=True)
    subprocess.run([java,"-cp",str(tmp_path),"SavedHeaderProbe"],check=True)
