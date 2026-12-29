"""Draw and tap the production badge row and SimpleTextView on an emulator."""
import re
import sys

from java_source import java_block
from run_android_formatting import ROOT, source, between, run_instrumentation

PACKAGE = 'app.materialless.badgetest'


def generate(out):
    def write(name, text):
        (out / (name + '.java')).write_text(f'package {PACKAGE};\n' + text, encoding='utf-8')

    for path in ('org/telegram/ui/ActionBar/SimpleTextView', 'app/exteraless/badges/MultiBadgeDrawable'):
        code = re.sub(r'^(?:package |import (?:static )?(?:org\.telegram|androidx)\.).*$', '', source(path + '.java'), flags=re.M)
        code = code.replace('app.exteraless.badges.', '').replace('@NonNull ', '').replace('@Nullable ', '')
        write(path.split('/')[-1], f'import static {PACKAGE}.AndroidUtilities.dp;\n' + code)

    container = source('org/telegram/ui/Components/ChatAvatarContainer.java')
    cell = source('org/telegram/ui/Cells/DialogCell.java')
    message = source('org/telegram/ui/Cells/ChatMessageCell.java')
    author = (java_block(message, 'private int updateNameBadges(')
              + java_block(message, 'private boolean checkNameBadgeMotionEvent(')
              + java_block(message, 'public com.exteragram.messenger.api.dto.BadgeDTO getNameBadge('))
    author = re.sub(r'(?:com\.exteragram\.messenger\.(?:api\.dto|badges)|app\.exteraless\.badges)\.', '', author)
    name_change = between(message, '        String newNameString = isNeedAuthorName()', '        if (drawForwardedName &&')
    name_change = name_change.replace('app.exteraless.badges.', '')
    assign = between(message, '            nameBadgeWidth = ', '            final int bookmarkReservedWidth')
    clear = between(message, '            nameWidth = 0;\n            nameBadgeWidth = ', '            nameOffsetX = 0;')
    profile = source('org/telegram/ui/ProfileActivity.java')
    chat = source('org/telegram/ui/ChatActivity.java')
    header = between(chat, '    public void updateTitle(boolean animated)', '        if (chatMode == MODE_SUGGESTIONS && currentChat != null)')
    header = header.replace('com.exteragram.messenger.badges.', '').replace('com.exteragram.messenger.api.dto.', '').replace('org.telegram.tgnet.', '').replace('app.exteraless.badges.', '')
    bindings = between(profile, '    private List<BadgeDTO> displayedBadges', '    private float lastEmojiStatusProgress;')
    bindings = bindings.replace('app.exteraless.badges.', '')
    update = java_block(cell, 'private void updateExtraBadges(')
    update = update.replace('org.telegram.tgnet.', '').replace('com.exteragram.messenger.api.dto.', '').replace('com.exteragram.messenger.badges.', '').replace('app.exteraless.badges.', '')
    reset = between(cell, '        drawPremium = false;\n', '        drawForwardIcon = false;')
    rtl = between(cell, 'if ((dialogMuted || drawUnmute || dialogMutedProgress > 0) && !drawVerified', '                if (left == 0)')
    ltr = java_block(cell, 'if ((dialogMuted || true)')
    layout = between(cell, 'final int left = nameMuteLeft - dp(2)', '                            extraBadges[i].setBounds(')
    test = (ROOT / 'tests/android/BadgeViewTest.java').read_text(encoding='utf-8')
    write('BadgeViewTest', test.replace('// TITLE_ICONS', java_block(container, 'public void setTitleIcons('))
          .replace('// TITLE_TOUCH', java_block(container, 'private boolean handleBadgeTouch('))
          .replace('// MESSAGE_BADGES', author).replace('// MESSAGE_ASSIGN', assign).replace('// MESSAGE_CLEAR', clear)
          .replace('// NAME_CHANGE', name_change)
          .replace('// RTL_LAYOUT', rtl).replace('// LTR_LAYOUT', ltr).replace('// BADGE_X', layout)
          .replace('// PROFILE', bindings).replace('// CELL_UPDATE', update).replace('// CELL_RESET', reset)
          .replace('// CHAT_HEADER', header + '    }'))
    write('Adapters', '''import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.text.*;
import android.view.View;
class AndroidUtilities {
    static final Point displaySize = new Point(360, 640);
    static final RectF rectTmp = new RectF();
    static final int touchSlop = 8;
    static int dp(float v) {return (int)Math.ceil(v);}
    static Typeface regular() {return Typeface.DEFAULT;}
}
class BadgesRepository {
    static final int MAX_BADGES = 3, MAX_PROFILE_SEALS = 4;
    static final BadgesRepository INSTANCE = new BadgesRepository();
    long version;
    long displayVersion() {return version;}
}
class Emoji {
    static boolean emojiDrawingUseAlpha;
    static CharSequence replaceEmoji(CharSequence text, Object metrics, boolean value) {return text;}
}
class AnimatedEmojiDrawable {
    static final int CACHE_TYPE_MESSAGES = 1, CACHE_TYPE_KEYBOARD = 2;
    static class SwapAnimatedEmojiDrawable extends Drawable {
        long id;
        int account = -1;
        boolean attached;
        SwapAnimatedEmojiDrawable(View parent, int size) {}
        SwapAnimatedEmojiDrawable(View parent, int size, int type) {}
        void setCurrentAccount(int value) {account = value;}
        void set(long value, boolean animated) {id = value;}
        void setParticles(boolean p, boolean a) {}
        void setColor(Integer color) {}
        void attach() {attached = true;}
        void detach() {attached = false;}
        public int getOpacity() {return PixelFormat.TRANSLUCENT;}
        public void setColorFilter(ColorFilter c) {}
        public void setAlpha(int a) {}
        public void draw(Canvas canvas) {
            Paint paint = new Paint();
            paint.setColor(0xff110000 | (int)id);
            canvas.drawRect(getBounds(), paint);
        }
    }
}
class SupporterSealDrawable {
    static void set(android.view.View c, AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable slot, long id, boolean animated) {slot.set(id, animated);}
}
class AnimatedEmojiSpan {
    static class EmojiGroupedSpans {void clearPositions() {}}
    static EmojiGroupedSpans update(Object... args) {return null;}
    static void release(Object... args) {}
    static void drawAnimatedEmojis(Object... args) {}
}
class DialogCell {static class FixedWidthSpan {FixedWidthSpan(int w) {}}}
class StaticLayoutEx {static Layout createStaticLayout(Object... args) {throw new AssertionError();}}
class EmptyStubSpan {}
class SpoilerEffect {
    static void addSpoilers(Object... args) {}
    Rect getBounds() {return new Rect();}
    void draw(Canvas canvas) {}
}
class Theme {static void setDrawableColor(Drawable d, int c) {}}
''')


if __name__ == '__main__':
    run_instrumentation(sys.argv[1], PACKAGE, 'BadgeViewTest', 'badge', generate)
