"""Opening the chat's common-groups row must not flash the expanded profile."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from java_source import java_block

UI = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui'
PROFILE = (UI / 'ProfileActivity.java').read_text()
MEDIA = (UI / 'Components/SharedMediaLayout.java').read_text()
CELL = (UI / 'Cells/UserInfoCell.java').read_text()


class DirectCommonGroupsTest(unittest.TestCase):
    def test_chat_row_opens_correct_tab_and_anchors_after_final_padding(self):
        self.assertIn('args.putBoolean("open_common", true)', CELL)
        self.assertIn('if (openCommonChats) {\n            initialTab = SharedMediaLayout.TAB_COMMON_GROUPS;', PROFILE)
        initial = PROFILE.index('if (openCommonChats && sharedMediaRow >= 0 && profileCommonGroupsCount() > 0)')
        self.assertGreater(initial, PROFILE.index('listView.setPadding(0, getHeaderExtraHeight(), 0, 0);'))
        self.assertGreater(initial, PROFILE.index('setupHeaderGlass();'))
        entry = java_block(PROFILE, 'if (openCommonChats && sharedMediaRow >= 0 && profileCommonGroupsCount() > 0)')
        for statement in ('savedScrollToSharedMedia = true;', 'savedScrollPosition = sharedMediaRow;',
                          'savedScrollOffset = 0;', 'scrollToSharedMedia(false);', 'extraHeight = 0;',
                          'setMediaHeaderVisible(true, false);', 'needLayout(false);'):
            self.assertIn(statement, entry)
        self.assertIn('extraHeight = openCommonChats && profileCommonGroupsCount() > 0 ? 0 : getHeaderExtraHeight();', PROFILE)
        self.assertIn('if (openSimilar || openGifts) {', PROFILE)
        immediate = java_block(PROFILE, 'private void setMediaHeaderVisible(boolean visible, boolean animated)')
        self.assertLess(immediate.index('if (!animated)'), immediate.index('headerAnimatorSet.start()'))
        self.assertIn('ACTIONBAR_HEADER_PROGRESS.set(actionBar, visible ? 1f : 0f)', immediate)

    def test_cached_rows_refresh_in_place_and_cold_load_is_not_blank(self):
        self.assertIn('if (initialTab == TAB_COMMON_GROUPS && did > 0)', MEDIA)
        self.assertIn('parent.getMessagesController().getCommonChats(did, false)', MEDIA)
        self.assertIn('commonGroupsAdapter.chats.addAll(cached.chats)', MEDIA)
        self.assertIn('!commonGroupsAdapter.firstLoaded', MEDIA)
        self.assertIn('if (max_id == 0) chats.clear();\n                    chats.addAll(res.chats)', MEDIA)
        adapter = MEDIA[MEDIA.index('private class CommonGroupsAdapter'):]
        self.assertIn('if (chats.isEmpty()) {', java_block(adapter, 'public int getItemCount()'))
        self.assertIn('return VIEW_TYPE_GROUP_LOADING;', java_block(adapter, 'public int getItemViewType('))
        self.assertIn('getClosestTab() != TAB_COMMON_GROUPS', java_block(MEDIA, 'public void setUserInfo('))

    @unittest.skipUnless(shutil.which('java'), 'JDK required')
    def test_native_anchor_and_cached_count_matrix(self):
        code = '''
class DirectGroups {
    static class UserFull { int common_chats_count; }
    static class MessagesController {
        static class CommonChatsList {int count; int getCount(){return count;}}
        CommonChatsList cached;
        CommonChatsList getCommonChats(long id, boolean create){assert id == 5 && !create;return cached;}
    }
    static class ListView {int padding; int getPaddingTop(){return padding;}}
    static class Manager {int row=-1, offset; void scrollToPositionWithOffset(int r,int o){row=r;offset=o;} void startSmoothScroll(LinearSmoothScrollerCustom s){throw new AssertionError();}}
    static class LinearSmoothScrollerCustom { static final int POSITION_TOP=0; LinearSmoothScrollerCustom(Object c,int mode,float speed){} void setTargetPosition(int r){} void setOffset(int o){} }
    UserFull userInfo; boolean openCommonChats; long userId=5; int sharedMediaRow=8;
    final MessagesController mc=new MessagesController(); final ListView listView=new ListView(); final Manager layoutManager=new Manager();
    MessagesController getMessagesController(){return mc;} Object getContext(){return null;}
    // METHODS
    public static void main(String[] args) {
        DirectGroups t = new DirectGroups();
        for (boolean open: new boolean[]{false,true}) for (int userCount: new int[]{-1,0,3,100}) for (int cache: new int[]{-1,0,2,20}) {
            t.openCommonChats=open; t.userInfo=userCount<0?null:new UserFull(); if(t.userInfo!=null)t.userInfo.common_chats_count=userCount;
            t.mc.cached=cache<0?null:new MessagesController.CommonChatsList(); if(t.mc.cached!=null)t.mc.cached.count=cache;
            assert t.profileCommonGroupsCount()==(open?Math.max(Math.max(0,userCount),Math.max(0,cache)):Math.max(0,userCount));
            for(int padding: new int[]{0,48,100,324,800}) {t.listView.padding=padding;t.scrollToSharedMedia(false);assert t.layoutManager.row==8;assert t.layoutManager.offset+padding==0;}
        }
        t.sharedMediaRow=-1;t.layoutManager.row=-1;t.scrollToSharedMedia(false);assert t.layoutManager.row==-1;
    }
}
'''
        methods = '\n'.join(java_block(PROFILE, sig) for sig in ('private int profileCommonGroupsCount()', 'public void scrollToSharedMedia(boolean animated)'))
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / 'DirectGroups.java'
            path.write_text(code.replace('// METHODS', methods))
            subprocess.run(['java', '-ea', str(path)], check=True)
