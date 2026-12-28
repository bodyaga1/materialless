"""Exercise the wiring and geometry of the profile-only Material redesigns."""
from pathlib import Path
import unittest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
PROFILE = (ROOT / 'org/telegram/ui/ProfileActivity.java').read_text()
GIFT = (ROOT / 'app/exteraless/gifts/VisualGiftSheet.java').read_text()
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

    def test_gift_routes_are_not_replaced(self):
        choose = java_block(GIFT, 'public static void choose(Context context, int account, TLRPC.User recipient, Theme.ResourcesProvider colors,\n                              Runnable openTelegram, Runnable onSent, java.util.function.BooleanSupplier stillCurrent)')
        self.assertIn('openTelegram.run()', choose)
        self.assertIn('new VisualGiftSheet(context, account, recipient, colors, onSent).show()', choose)
        self.assertIn('!stillCurrent.getAsBoolean()', choose)
        self.assertIn('getClientUserId() != sender', choose)
        self.assertIn('sheet.addAction', choose)
        self.assertIn('new AlertDialog.Builder(context, colors)', choose)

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

    def test_avatar_counter_follows_expanded_gallery_and_keeps_classic(self):
        counter = java_block(PROFILE, 'private class PagerIndicatorView extends View')
        bounds = java_block(counter, 'private void updateIndicatorRect()')
        self.assertIn('isPulledDown && avatarsViewPager.getRealCount() > 20', counter)
        self.assertIn('if (expressiveProfile == null)', bounds)
        self.assertIn('getMeasuredWidth() - dp(54f)', bounds)
        self.assertIn('avatarsViewPager.getX() + avatarsViewPager.getWidth() / 2f', bounds)
        self.assertIn('photoBottom - getActionsExtraHeight()', bounds)
        self.assertIn('controlsTop - dp(68)', bounds)
        self.assertIn('nameTop - dp(8)', bounds)
        self.assertIn('addOnLayoutChangeListener', counter)
        self.assertIn('ExpressiveStyle.ink(fill)', counter)
        for width, actions in ((360, 92), (393, 140), (720, 140)):
            # Expanded gallery includes the action area beneath its square photo; the badge must clear both.
            photo_bottom = width + actions
            controls_top = photo_bottom - actions
            label_top = controls_top - 57
            bottom = min(controls_top - 68, label_top - 8)
            self.assertGreaterEqual(bottom - 26, 80)
            self.assertLessEqual(bottom + 8, label_top)
            self.assertLessEqual(bottom + 68, controls_top)


if __name__ == '__main__':
    unittest.main()
