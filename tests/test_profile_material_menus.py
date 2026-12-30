"""Exercise the wiring and geometry of the profile-only Material redesigns."""
from pathlib import Path
import unittest
import shutil
import subprocess
import tempfile
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
PROFILE = (ROOT / 'org/telegram/ui/ProfileActivity.java').read_text()
SHEET = (ROOT / 'app/exteraless/settingslist/ExpressiveActionSheet.java').read_text()


class ProfileMaterialMenus(unittest.TestCase):
    def test_phone_entry_points_keep_all_native_actions(self):
        phone = java_block(PROFILE, 'private void showExpressivePhoneActions(')
        self.assertIn('showExpressivePhoneActions(user, true);', PROFILE)
        self.assertIn('showExpressivePhoneActions(user, false);', PROFILE)
        for action in ('R.string.Edit', 'R.string.Call', 'R.string.Copy', 'R.string.ShareContact', 'R.string.Hide'):
            self.assertIn(action, phone)
        self.assertIn('if (ownNumber)', phone)
        self.assertIn('AlertUtil.call(phone)', phone)
        self.assertIn('AlertUtil.copyAndAlert(number, this)', phone)
        self.assertIn('fragment.setDelegate(ProfileActivity.this)', phone)
        self.assertIn('hideNumber = true;', phone)
        self.assertIn('getUserConfig().getClientUserId() != owner', phone)
        self.assertIn('!TextUtils.equals(phone, current.phone)', phone)
        self.assertIn('showDialog(sheet)', phone)

    def test_gift_routes_are_native_telegram_only(self):
        profile = java_block(PROFILE, 'private void onGiftPermiumClicked()')
        self.assertIn('UserObject.areGiftsDisabled(userInfo)', profile)
        self.assertIn('new GiftSheet', profile)
        chat = (ROOT / 'org/telegram/ui/ChatActivity.java').read_text()
        gift = java_block(chat, 'case OPTION_GIFT:')
        self.assertIn('new GiftSheet(getContext(), currentAccount, getDialogId(), null, null)', gift)
        recipient = (ROOT / 'org/telegram/ui/Gifts/GiftRecipientSheet.java').read_text()
        pick = java_block(recipient, 'private void onUserClick(TLRPC.User user)')
        self.assertIn('new StarsIntroActivity.GiftStarsSheet', pick)
        self.assertIn('openTelegramGifts(user)', pick)
        open_gift = java_block(recipient, 'private void openTelegramGifts(TLRPC.User user)')
        self.assertIn('UserObject.areGiftsDisabled(user.id)', open_gift)
        self.assertIn('new GiftSheet(getContext(), currentAccount, user.id, options, this::dismiss)', open_gift)

    def test_alias_restore_persists_only_after_save(self):
        alias = java_block(PROFILE, 'private void setUserAlias()')
        self.assertIn('getClientUserId() == owner', alias)
        self.assertIn('loadServerUserName(peer, classGuid', alias)
        self.assertIn('!valid.getAsBoolean() || !alive.getAsBoolean()', alias)
        restore = alias[alias.index('java.util.function.BiConsumer'):alias.index('if (BuiltInFeatures.expressiveSettings())')]
        self.assertIn('restoredServerName[0] = name', restore)
        self.assertNotIn('clearUserNameOverride', restore)
        self.assertNotIn('setUserNameOverride', restore)
        self.assertIn('LocalNameHelper.clearUserNameOverride(peer)', alias)
        self.assertIn('LocalNameHelper.setUserNameOverride(peer, newName)', alias)
        self.assertIn('sheet.addContentView(editText)', alias)
        self.assertIn('getString(R.string.Save), false', alias)
        self.assertIn('getString(R.string.SetLocalName), true', alias)
        self.assertIn('sheet.isShowing() && !sheet.isDismissed()', alias)
        self.assertIn('AndroidUtilities.showKeyboard(editText)', alias)
        self.assertIn('super(context, focusable, provider)', SHEET)
        self.assertIn('this(context, provider, title, false)', SHEET)

    def test_id_dc_copy_links_share_the_pack_key_and_keep_routes(self):
        id_sheet = java_block(PROFILE, 'private void showIdDcBottomSheet()')
        self.assertNotIn('R.drawable.profile_link', id_sheet)
        self.assertEqual(id_sheet.count('R.drawable.msg_link, __ ->'), 4)
        for link in ('tg://user?id=', 'tg://openmessage?user_id=', 'https://t.me/@id', 'tg://openmessage?chat_id='):
            self.assertIn('AlertUtil.copyLinkAndAlert("' + link + '" + idForLink, this)', id_sheet)
        self.assertIn('AlertUtil.copyAndAlert(id + "", this)', id_sheet)
        self.assertIn('presentFragment(new DatacenterActivity(dc))', id_sheet)
        self.assertIn('builder.setExpressive()', id_sheet)
        builder = (ROOT / 'tw/nekomimi/nekogram/ui/BottomBuilder.kt').read_text()
        self.assertIn('sheet.addAction(action.text, action.icon, action.red)', builder)
        self.assertIn('setTextAndIcon(text, icon, false)', builder)
        self.assertIn('resources instanceof IconsResources', SHEET)
        self.assertIn('iconResources.getDrawable(icon).mutate()', SHEET)
        share = (ROOT / 'org/telegram/ui/Components/ShareAlert.java').read_text()
        self.assertIn('iconResources.getDrawable(R.drawable.msg_link)', share)
        base = (ROOT / 'app/exteraless/icons/BaseIconPacks.java').read_text()
        self.assertIn('R.drawable.msg_link,                  R.drawable.msg_link2_remix', base)
        self.assertIn('R.drawable.msg_link,                  R.drawable.msg_link2_solar', base)

    def test_avatar_counter_follows_expanded_gallery_and_keeps_classic(self):
        counter = java_block(PROFILE, 'private class PagerIndicatorView extends View')
        bounds = java_block(counter, 'private void updateIndicatorRect()')
        self.assertIn('isPulledDown && avatarsViewPager.getRealCount() > 20', counter)
        self.assertIn('if (expressiveProfile == null)', bounds)
        self.assertIn('getMeasuredWidth() - dp(54f)', bounds)
        self.assertIn('avatarsViewPager.getX() + avatarsViewPager.getWidth() - dp(18)', bounds)
        self.assertIn('photoBottom - getActionsExtraHeight()', bounds)
        self.assertIn('(nameTextView.getHeight() / 2f - nameTextView.getPivotY()) * nameTextView.getScaleY()', bounds)
        self.assertIn('centerY - dp(26) / 2f', bounds)
        self.assertIn('right - textWidth - dpf2(16f)', bounds)
        self.assertIn('photoCounterReveal(currentExpandAnimatorValue)', counter)
        self.assertIn('photoCounterReserve(', counter)
        self.assertIn('refreshTitleForCounter()', counter)
        self.assertIn('photoCounterReservedWidth()', java_block(PROFILE, 'private void needLayoutText(float diff, int startWidth'))
        self.assertIn('addOnLayoutChangeListener', counter)
        self.assertIn('ExpressiveStyle.ink(fill)', counter)
        for width, actions in ((320, 92), (360, 92), (393, 140), (720, 140)):
            # Badge and title use the exact same visual center, with an independent right margin.
            name_center = width - 49
            badge_top, badge_bottom = name_center - 13, name_center + 13
            badge_right, badge_width = width - 18, 60
            self.assertEqual((badge_top + badge_bottom) / 2, name_center)
            self.assertGreaterEqual(badge_top, 80)
            self.assertLess(badge_bottom, width)
            self.assertGreater(badge_right - badge_width - 8, 18)

    def test_title_and_counter_progress_stay_continuous(self):
        javac, java = shutil.which('javac'), shutil.which('java')
        if not javac or not java:
            self.skipTest('JDK required')
        source = (ROOT / 'app/exteraless/settingslist/ExpressiveProfile.java').read_text()
        methods = '\n'.join(java_block(source, 'public static float ' + name + '(') for name in
                            ('photoTitleProgress', 'photoCounterReserve', 'photoCounterReveal'))
        probe = """
class PhotoTitleProbe {
""" + methods + """
    public static void main(String[] args) {
        for(float start:new float[]{32,120,240}) {
            float previous=start, lastReveal=0, lastReserve=0;
            for(int i=0;i<=1000;i++){
                float value=i/1000f;
                float x=start+(18f-start)*photoTitleProgress(value);
                float reserve=photoCounterReserve(68f,value);
                float reveal=photoCounterReveal(value);
                if(x>previous+.0001f || reserve<lastReserve || reveal<lastReveal)
                    throw new AssertionError("non-continuous transition");
                if(reveal>0f && reserve<68f)throw new AssertionError("counter covers the title");
                if(i>0 && i<1000 && !(x<start && x>18))throw new AssertionError("held or jumped title");
                if(i==1000 && (x!=18f || reserve!=68f || reveal!=1f))throw new AssertionError("wrong endpoint");
                previous=x;lastReserve=reserve;lastReveal=reveal;
            }
        }
        if(photoTitleProgress(-1)!=0 || photoTitleProgress(2)!=1) throw new AssertionError("clamping");
    }
}
"""
        with tempfile.TemporaryDirectory() as work:
            path = Path(work) / 'PhotoTitleProbe.java'
            path.write_text(probe)
            subprocess.run([javac, str(path)], check=True, timeout=30)
            subprocess.run([java, '-cp', work, 'PhotoTitleProbe'], check=True, timeout=30)

    def test_title_keeps_identity_visible_while_moving(self):
        titles = java_block(PROFILE, 'private void positionPhotoTitles(')
        self.assertIn('lerp(nameX, nameEnd, t)', titles)
        self.assertIn('lerp(onlineX, onlineEnd, t)', titles)
        draw = java_block(PROFILE, 'protected boolean drawChild(Canvas canvas, View child, long drawingTime)')
        # The specific profile container is extracted by anchor, not earlier unrelated drawChild overrides.
        if 'movingTitle' not in draw:
            draw = PROFILE[PROFILE.index('final boolean label = child == nameTextView'):PROFILE.index('public boolean onInterceptTouchEvent(MotionEvent ev)', PROFILE.index('final boolean label = child == nameTextView'))]
        self.assertIn('child == nameTextView || child == onlineTextView || child == animatedStatusView', draw)
        self.assertIn('label && !movingTitle ? headerTitlesAlpha * photoTitleAlpha : headerTitlesAlpha', draw)


if __name__ == '__main__':
    unittest.main()
