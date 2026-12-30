import android.graphics.*;
import android.graphics.drawable.*;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import java.util.*;
import static app.materialless.badgetest.AndroidUtilities.dp;

public class BadgeViewTest extends android.app.Instrumentation {
    int passed, total, clicked;
    final StringBuilder output = new StringBuilder();
    SimpleTextView titleTextView;
    MultiBadgeDrawable badgeEmojiDrawable;
    boolean rightDrawableIsScamOrVerified, rightDrawableIsScam;
    String rightDrawable2ContentDescription;
    static class R {static class string {static int NotificationsMuted;}}
    String getString(int id) {return "muted";}
    void checkActionBar(boolean animated) {}
    // TITLE_ICONS
    MultiBadgeDrawable.Tap badgeTap;
    // TITLE_TOUCH

    static class TLObject {
        long id, linked_monoforum_id;
        TLObject() {}
        TLObject(long id) {this.id = id;}
    }
    static class BadgeDTO {
        final long id;
        BadgeDTO(long id) {this.id = id;}
        long getDocumentId() {return id;}
    }
    static class TLRPC {
        static class User extends TLObject {User(long id) { super(id); }}
        static class Chat extends TLObject {Chat(long id) { super(id); }}
    }
    static class BadgesController {
        static final BadgesController INSTANCE = new BadgesController();
        List<BadgeDTO> shown = List.of();
        long lastBadge;
        void showBadgeBulletin(Chat fragment, BadgeDTO badge, TLObject peer, Object theme, int account) {lastBadge = badge.id;}
        List<BadgeDTO> getBadges(TLObject owner) {
            if (owner == null) return List.of();
            return owner.id == 0 ? shown : List.of(new BadgeDTO(owner.id));
        }
        List<BadgeDTO> getProfileBadges(TLObject owner) { return getBadges(owner); }
    }
    static class Chat {
        static final int MODE_DEFAULT = 0, MODE_SAVED = 3, MODE_SUGGESTIONS = 4;
        static class ChatObject {static boolean isMonoForum(TLObject chat) {return chat != null;}}
        boolean isSubscriberSuggestions;
        int chatMode;
        int currentAccount = 2;
        Object getResourceProvider() {return null;}
        TLObject currentUser, currentChat;
        long threadMessageId;
        class Header {
            long[] ids;
            MultiBadgeDrawable.Tap tap;
            void setBadgeDocumentIds(long[] value) {ids = value; tap = null;}
            void setBadgeTap(MultiBadgeDrawable.Tap value) {tap = value;}
        }
        final Header avatarContainer = new Header();
        void updateFeedTabBackButton() {}
        boolean isFeedSearch() {return false;}
        Chat getMessagesController() {return this;}
        TLObject getUserOrChat(long id) {return id == 404 || id == 0 ? null : new TLObject(id < 0 ? 100 - id : id);}
        // CHAT_HEADER
    }
    final int currentAccount = 2;
    boolean fragmentViewAttached = true;
    SimpleTextView nameTextView;
    MultiBadgeDrawable badgeDrawable;
    void updateEmojiStatusDrawableColor() {}
    // PROFILE

    static class Cell extends View {
        Cell(android.content.Context c) {super(c);}
        final int currentAccount = 2;
        final AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable[] extraBadges = new AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable[2];
        int extraBadgeCount;
        boolean drawPremium, attachedToWindow = true;
        // CELL_UPDATE
        void reset() {
            // CELL_RESET
        }
    }

    static class MessageObject {String customName;}
    static class MessageCell extends View {
        MessageCell(android.content.Context context) {super(context);}
        final TLObject currentUser = new TLObject(14);
        final int currentAccount = 2;
        int nameWidth, nameBadgeWidth;
        long nameBadgeVersion = -1, nameBadgeOwner;
        List<BadgeDTO> nameBadges = Collections.emptyList();
        boolean drawNameLayout = true;
        Object nameLayout = new Object();
        MessageCell delegate = this;
        long selected = -1;
        float getEventX(MotionEvent e) {return e.getX();}
        float getEventY(MotionEvent e) {return e.getY() - 8;}
        void didPressNameBadge(MessageCell cell, TLObject user, int index) {
            selected = cell.getNameBadge(user.id, index).getDocumentId();
        }
        void touch(int action, float x, float y) {
            MotionEvent e = MotionEvent.obtain(0, 1, action, x, y, 0);
            checkNameBadgeMotionEvent(e);
            e.recycle();
        }
        String currentNameString = "Sender";
        String getAuthorName() {return currentNameString;}
        boolean isNeedAuthorName() {return true;}
        boolean needsRebind() {
            // NAME_CHANGE
            return false;
        }
        boolean attachedToWindow = true;
        MultiBadgeDrawable nameBadgeDrawable;
        // MESSAGE_BADGES
        void bind(boolean needAuthorName, boolean viaBot, boolean viaGuestBot) {
            MessageObject messageObject = new MessageObject();
            if (needAuthorName || viaBot || viaGuestBot) {
                // MESSAGE_ASSIGN
            } else {
                // MESSAGE_CLEAR
            }
        }
        AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable first() {
            try {
                var field = MultiBadgeDrawable.class.getDeclaredField("items");
                field.setAccessible(true);
                return ((AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable[]) field.get(nameBadgeDrawable))[0];
            } catch (Exception e) {throw new AssertionError(e);}
        }
    }

    static class Icon extends ColorDrawable {
        Icon() {super(0xff00ff00);}
        public int getIntrinsicWidth() {return 16;}
        public int getIntrinsicHeight() {return 16;}
    }
    static class Theme {
        static Icon dialogs_muteDrawable = new Icon(), dialogs_verifiedDrawable = new Icon(),
                dialogs_fakeDrawable = new Icon(), dialogs_scamDrawable = new Icon();
    }
    static class LocaleController {static boolean isRTL;}
    void layout(boolean rtl, int count) {
        LocaleController.isRTL = rtl;
        int nameLeft = 120, nameWidth = 80, extraBadgeCount = count - 1, drawScam = 0;
        int nameMuteLeft = 0, nameMutedIconLeft = 0;
        boolean dialogMuted = true, drawUnmute = false, drawVerified = false, drawPremium = true;
        float dialogMutedProgress = 1;
        if (rtl) {
            double widthpx = 80;
            float left = 0;
            // RTL_LAYOUT
        } else {
            float left = 80;
            // LTR_LAYOUT
        }
        int start = nameMuteLeft - dp(2), end = start + dp(22);
        for (int i = 0; i < extraBadgeCount; ++i) {
            // BADGE_X
            start = Math.min(start, left);
            end = Math.max(end, left + dp(22));
        }
        check(end - start == count * dp(22), "overlapping badges");
        check(rtl ? end <= nameLeft : start >= nameLeft + nameWidth, "badge on top of name");
        check(rtl ? nameMutedIconLeft + 16 <= start : nameMutedIconLeft >= end, "badge on top of mute icon");
    }

    void test(String name, Runnable run) {
        total++;
        try {run.run(); passed++;} catch (Throwable t) {output.append(name).append(": ").append(t).append('\n');}
    }
    void check(boolean ok, String detail) {if (!ok) throw new AssertionError(detail);}
    void draw(int width) {
        titleTextView.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(60, View.MeasureSpec.EXACTLY));
        titleTextView.layout(0, 0, width, 60);
        titleTextView.draw(new Canvas(Bitmap.createBitmap(width, 60, Bitmap.Config.ARGB_8888)));
    }
    void create() {
        titleTextView = new SimpleTextView(getTargetContext());
        new FrameLayout(getTargetContext()).addView(titleTextView);
        titleTextView.setTextSizePx(18);
        titleTextView.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        titleTextView.setText("Name");
        titleTextView.setScrollNonFitText(true);
        badgeEmojiDrawable = new MultiBadgeDrawable(titleTextView, 24);
        badgeEmojiDrawable.set(new long[]{11,22,33}, false);
        titleTextView.setRightDrawable(new Icon());
        titleTextView.setRightDrawable2(badgeEmojiDrawable);
        titleTextView.setRightDrawable2OnClick(v -> clicked = badgeEmojiDrawable.indexAtX(titleTextView.getLastRightDrawable2TapX()));
        clicked = -1;
        draw(320);
    }
    void event(int action, float x) {
        MotionEvent ev = MotionEvent.obtain(0, 1, action, x, 30, 0);
        titleTextView.onTouchEvent(ev);
        ev.recycle();
    }
    void tap(float x) {event(MotionEvent.ACTION_DOWN, x); event(MotionEvent.ACTION_UP, x);}
    void scroll(float x) {
        try {
            var field = SimpleTextView.class.getDeclaredField("scrollingOffset");
            field.setAccessible(true);
            field.setFloat(titleTextView, x);
        } catch (Exception e) {throw new AssertionError(e);}
    }
    void checkViews() {
        test("title owner, caption and refresh", () -> {
            Chat chat = new Chat();
            chat.currentUser = new TLRPC.User(0);
            BadgesController.INSTANCE.shown = List.of(new BadgeDTO(15), new BadgeDTO(17));
            chat.updateTitle(false);
            chat.avatarContainer.tap.onBadge(1);
            check(BadgesController.INSTANCE.lastBadge == 17, "wrong header caption");
            BadgesRepository.INSTANCE.version++;
            chat.avatarContainer.tap.onBadge(0);
            check(BadgesController.INSTANCE.lastBadge == 17, "stale caption");
        });
        for (boolean second : new boolean[]{false,true}) test("header slot " + second, () -> {
            create();
            badgeTap = index -> clicked = index;
            titleTextView.setRightDrawable2OnClick(null);
            if (!second) {
                titleTextView.setRightDrawable2(null);
                titleTextView.setRightDrawable(badgeEmojiDrawable);
            }
            setTitleIcons(null, new Icon());
            draw(320);
            for (int i=0; i<4; i++) {
                clicked = -1;
                for (int action : new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}) {
                    MotionEvent ev = MotionEvent.obtain(0, 1, action, badgeEmojiDrawable.getBounds().left + 12 + i * 25, 30, 0);
                    handleBadgeTouch(ev);
                    ev.recycle();
                }
                check(clicked == (i==3 ? -1 : i), "hit " + i + " -> " + clicked);
            }
        });
        for (int mode = 0; mode < 10; mode++) {
            int scenario = mode;
            test("message caption " + mode, () -> {
                var cell = new MessageCell(getTargetContext());
                cell.currentUser.id = 0;
                BadgesController.INSTANCE.shown = List.of(new BadgeDTO(21),new BadgeDTO(22),new BadgeDTO(23));
                cell.bind(true, false, false);
                cell.nameBadgeDrawable.setBounds(70, 10, 126, 28);
                int x = 79 + 19 * (scenario % 3);
                cell.touch(MotionEvent.ACTION_DOWN, x, 27);
                switch (scenario) {
                    case 3: cell.touch(MotionEvent.ACTION_CANCEL, x, 27); break;
                    case 4: cell.touch(MotionEvent.ACTION_MOVE, 150, 27); break;
                    case 5: cell.bind(true, false, false); break;
                    case 6: BadgesRepository.INSTANCE.version++; break;
                    case 7: cell.currentUser.id = 99; break;
                    case 8: x += 19; break;
                    case 9: cell.attachedToWindow = false; break;
                }
                cell.touch(MotionEvent.ACTION_UP, x, 27);
                check(cell.selected == (scenario < 3 ? scenario + 21 : -1), "unexpected caption " + cell.selected);
            });
        }
        test("same sender, different badge list", () -> {
            var cell = new MessageCell(getTargetContext());
            cell.bind(true, false, false);
            check(!cell.needsRebind(), "unchanged list caused a rebind");
            BadgesRepository.INSTANCE.version++;
            check(cell.needsRebind(), "row kept its previous badge list");
            cell.bind(true, false, false);
            check(!cell.needsRebind(), "rebind did not consume the new list");
        });
        test("sender account", () -> {
            var cell = new MessageCell(getTargetContext());
            cell.bind(true, false, false);
            check(cell.nameBadgeWidth == 22 && cell.first().id == 14 && cell.first().account == 2, "wrong sender account");
        });
        for (int mode : new int[]{0, 1, 2}) {
            test("rebind sender " + mode, () -> {
                var cell = new MessageCell(getTargetContext());
                cell.bind(true, false, false);
                check(cell.first().attached, "sender badge missing");
                cell.bind(false, mode == 1, mode == 2);
                check(!cell.first().attached && cell.nameBadgeDrawable.count() == 0 && cell.nameBadgeWidth == 0,
                        "still attached to previous author");
                cell.bind(true, false, false);
                check(cell.first().attached && cell.nameBadgeWidth == 22, "sender not restored");
            });
        }
        for (int id : new int[]{33, -12, 404}) {
            test("saved dialog " + id, () -> {
                var chat = new Chat();
                chat.currentUser = new TLObject(1);
                chat.threadMessageId = id;
                chat.chatMode = Chat.MODE_SAVED;
                chat.updateTitle(false);
                var ids = chat.avatarContainer.ids;
                check(id == 404 ? ids.length == 0 : ids.length == 1 && ids[0] == (id < 0 ? 100 - id : id), Arrays.toString(ids));
            });
        }
        test("suggestion sender and linked channel", () -> {
            var chat = new Chat();
            chat.currentChat = new TLObject(5);
            chat.currentChat.linked_monoforum_id = 7;
            chat.chatMode = Chat.MODE_SUGGESTIONS;
            for (int id : new int[]{33, -12, 0, 404}) {
                chat.threadMessageId = id;
                chat.updateTitle(false);
                long expected = id == 0 ? 107 : id == 404 ? 5 : id < 0 ? 100 - id : id;
                check(Arrays.equals(chat.avatarContainer.ids, new long[]{expected}), Arrays.toString(chat.avatarContainer.ids));
            }
        });
        for (boolean rtl : new boolean[]{true, false}) for (int n = 1; n <= 3; n++) {
            final int count = n;
            test((rtl ? "RTL" : "LTR") + count, () -> layout(rtl, count));
        }
        test("width", () -> {
            create();
            check(Math.abs(titleTextView.getExactWidthIncludeDrawables() - badgeEmojiDrawable.getBounds().right) <= 1,
                    titleTextView.getExactWidthIncludeDrawables() + " vs " + badgeEmojiDrawable.getBounds().right);
        });
        test("tap every badge", () -> {
            create();
            for (int i = 0; i < 3; i++) {
                tap(badgeEmojiDrawable.getBounds().left + 12 + 25 * i);
                check(clicked == i, "tapped " + i + ", got " + clicked);
            }
        });
        test("scrolling title", () -> {
            create();
            titleTextView.setText("A long profile name with three badges");
            draw(180);
            float offset = badgeEmojiDrawable.getBounds().left - 45;
            scroll(offset);
            draw(180);
            tap(82);
            check(clicked == 1, "tapped visible second badge, got " + clicked);
        });
        test("cancel gesture", () -> {
            create();
            float x = badgeEmojiDrawable.getBounds().centerX();
            event(MotionEvent.ACTION_DOWN, x); event(MotionEvent.ACTION_CANCEL, x); event(MotionEvent.ACTION_UP, x);
            check(clicked == -1, "cancelled badge tap");
        });
        test("rebind during gesture", () -> {
            create();
            float x = badgeEmojiDrawable.getBounds().centerX();
            event(MotionEvent.ACTION_DOWN, x);
            titleTextView.setRightDrawable2OnClick(null);
            titleTextView.setRightDrawable2OnClick(v -> clicked = 4);
            event(MotionEvent.ACTION_UP, x);
            check(clicked == -1, "tap delivered to new listener");
        });
        test("width after change", () -> {
            create();
            badgeEmojiDrawable.set(new long[]{11}, false);
            check(titleTextView.isLayoutRequested(), "stale intrinsic width");
        });
        test("status and badges", () -> {
            create();
            setTitleIcons(null, null);
            check(titleTextView.getRightDrawable2() == badgeEmojiDrawable, "badges cleared");
        });
        test("mute and unmute", () -> {
            create();
            Icon mute = new Icon();
            setTitleIcons(null, mute);
            draw(320);
            check(titleTextView.getRightDrawable2().getIntrinsicWidth() >= 90, "missing mute icon or badges");
            check(mute.getBounds().left > badgeEmojiDrawable.getBounds().right && mute.getBounds().width() == 16, "overlap");
            setTitleIcons(null, null);
            check(titleTextView.getRightDrawable2() == badgeEmojiDrawable, "badges not restored");
        });
        test("single badge slot", () -> {
            create();
            titleTextView.setRightDrawable2(null);
            titleTextView.setRightDrawable(badgeEmojiDrawable);
            Icon mute = new Icon();
            setTitleIcons(null, mute);
            check(titleTextView.getRightDrawable2() == mute && titleTextView.getRightDrawable() == badgeEmojiDrawable, "extra badge");
        });
        test("fourth profile badge and chat three-slot separation", () -> {
            create();
            badgeEmojiDrawable.set(new long[]{11,22,33,44}, false);
            check(badgeEmojiDrawable.count() == 3, "chat must retain legacy limit");
            nameTextView = titleTextView;
            var owner = new TLObject();
            BadgesController.INSTANCE.shown = List.of(new BadgeDTO(11), new BadgeDTO(22), new BadgeDTO(33), new BadgeDTO(44));
            nameTextView.setRightDrawable2(getBadgeDrawable(profileBadges(owner, false), false));
            nameTextView.setRightDrawable2OnClick(v -> clicked = (int)tappedBadge().id);
            draw(320);
            check(badgeDrawable.count() == 4 && badgeDrawable.getBounds().width() == 4 * 24 + 3, "profile fourth seal width");
            tap(badgeDrawable.getBounds().left + 12 + 25 * 3);
            check(clicked == 44, "fourth seal not independently clickable");
        });
        test("profile changed after drawing", () -> {
            create();
            nameTextView = titleTextView;
            var owner = new TLObject();
            var badges = List.of(new BadgeDTO(10), new BadgeDTO(12));
            BadgesController.INSTANCE.shown = badges;
            nameTextView.setRightDrawable2(getBadgeDrawable(profileBadges(owner, false), false));
            nameTextView.setRightDrawable2OnClick(v -> clicked = (int)tappedBadge().id);
            draw(320);
            BadgesController.INSTANCE.shown = List.of(new BadgeDTO(21), new BadgeDTO(22));
            tap(badgeDrawable.getBounds().left + 37);
            check(clicked == 12, "wrong label " + clicked);
        });
        test("recycled row", () -> {
            var cell = new Cell(getTargetContext());
            BadgesController.INSTANCE.shown = List.of(new BadgeDTO(11), new BadgeDTO(22), new BadgeDTO(33));
            cell.updateExtraBadges(BadgesController.INSTANCE.shown);
            check(cell.extraBadges[1].attached, "missing third badge");
            cell.reset();
            check(cell.extraBadgeCount == 0 && !cell.extraBadges[0].attached && !cell.extraBadges[1].attached, "still attached");
        });
        test("badge account", () -> {
            var cell = new Cell(getTargetContext());
            BadgesController.INSTANCE.shown = List.of(new BadgeDTO(11), new BadgeDTO(22));
            cell.updateExtraBadges(BadgesController.INSTANCE.shown);
            check(cell.extraBadges[0].account == 2, "using selected account");
        });
        test("status while scrolling", () -> {
            create();
            titleTextView.setRightDrawableOnClick(v -> clicked = 7);
            titleTextView.setText("A long profile name with status and badges");
            draw(180);
            scroll(titleTextView.getRightDrawable().getBounds().left - 42);
            draw(180);
            tap(50);
            check(clicked == 7, "status is not clickable");
        });
    }
    @Override public void onCreate(android.os.Bundle args) {start();}
    @Override public void onStart() {
        runOnMainSync(this::checkViews);
        android.os.Bundle result = new android.os.Bundle();
        result.putString("stream", output.toString() + passed + " / " + total + " Android badge checks passed\n");
        finish(passed == total ? android.app.Activity.RESULT_OK : android.app.Activity.RESULT_CANCELED, result);
    }
}
