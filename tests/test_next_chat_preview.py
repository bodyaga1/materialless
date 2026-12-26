"""Regression coverage for the account used by pull-to-next navigation."""
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

from java_source import java_block

DRAWABLE = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui/ChatPullingDownDrawable.java"


@unittest.skipUnless(shutil.which("java"), "JDK required")
class NextChatPreviewTest(unittest.TestCase):
    def test_preview_selects_unread_channel_within_its_account(self):
        selector = java_block(DRAWABLE.read_text(encoding="utf-8"), "static TLRPC.Dialog getNextUnreadDialog(int account,")
        harness = """
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

class NextChatPreviewTest {
    static class TLRPC {
        static class Chat {
            final boolean megagroup;
            final String restriction_reason;
            Chat(boolean megagroup, String restrictionReason) {
                this.megagroup = megagroup;
                restriction_reason = restrictionReason;
            }
        }
        static class Dialog {
            final long id;
            final int unread_count;
            Dialog(long id, int unreadCount) { this.id = id; unread_count = unreadCount; }
        }
    }

    static class DialogObject {
        static boolean isChannel(TLRPC.Dialog dialog) { return dialog.id < 0; }
    }

    static class MessagesController {
        record DialogFilter(int id, ArrayList<TLRPC.Dialog> dialogs) {}
        final Map<Long, TLRPC.Chat> chats = new LinkedHashMap<>();
        final Folders dialogsByFolder = new Folders();
        final Map<Integer, DialogFilter> dialogFiltersById = new LinkedHashMap<>();
        final ArrayList<DialogFilter> dialogFilters = new ArrayList<>();
        TLRPC.Chat getChat(long id) { return chats.get(id); }
        ArrayList<TLRPC.Dialog> getDialogs(int id) { return dialogsByFolder.rows.get(id); }
        boolean isPromoDialog(long id, boolean unused) { return id == -99; }
        String getRestrictionReason(String restriction) { return restriction; }
    }

    static class Folders {
        final Map<Integer, ArrayList<TLRPC.Dialog>> rows = new LinkedHashMap<>();
        int size() { return rows.size(); }
        int keyAt(int index) { return new ArrayList<>(rows.keySet()).get(index); }
    }

    static class AccountInstance {
        static final MessagesController[] accounts = {new MessagesController(), new MessagesController()};
        static AccountInstance getInstance(int account) { return new AccountInstance(account); }
        final int index;
        AccountInstance(int index) { this.index = index; }
        MessagesController getMessagesController() { return accounts[index]; }
    }

    // SELECTOR

    public static void main(String[] args) {
        MessagesController a = AccountInstance.accounts[0];
        MessagesController b = AccountInstance.accounts[1];
        TLRPC.Dialog foreign = new TLRPC.Dialog(-10, 5);
        TLRPC.Dialog current = new TLRPC.Dialog(-9, 3);
        TLRPC.Dialog next = new TLRPC.Dialog(-11, 4);
        TLRPC.Dialog read = new TLRPC.Dialog(-12, 0);
        TLRPC.Dialog group = new TLRPC.Dialog(-13, 1);
        TLRPC.Dialog restricted = new TLRPC.Dialog(-14, 1);
        a.chats.put(10L, new TLRPC.Chat(false, null));
        a.dialogsByFolder.rows.put(0, new ArrayList<>(List.of(foreign)));
        for (long id : new long[]{9, 11, 12}) b.chats.put(id, new TLRPC.Chat(false, null));
        b.chats.put(13L, new TLRPC.Chat(true, null));
        b.chats.put(14L, new TLRPC.Chat(false, "restricted"));
        b.dialogsByFolder.rows.put(0, new ArrayList<>(List.of(current, read, group, restricted)));
        b.dialogsByFolder.rows.put(1, new ArrayList<>(List.of(next)));
        int[] params = new int[3];
        assert getNextUnreadDialog(0, -9, 0, 0, true, params) == foreign;
        assert getNextUnreadDialog(1, -9, 0, 0, true, params) == next;
        assert params[0] == 1 && params[1] == 1 && params[2] == 0;
        assert getNextUnreadDialog(1, -9, 0, 0, false, params) == null;
        assert getNextUnreadDialog(1, -11, 1, 0, true, params) == current;
    }
}
"""
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "NextChatPreviewTest.java"
            path.write_text(harness.replace("// SELECTOR", selector))
            subprocess.run(["java", "-ea", str(path)], check=True)

    def test_fast_release_and_cancelled_classic_transition(self):
        chat = DRAWABLE.with_name("ChatActivity.java").read_text(encoding="utf-8")
        drawable = DRAWABLE.read_text(encoding="utf-8")
        chat_methods = "\n".join(java_block(chat, signature) for signature in (
            "private boolean hasPendingForwardHistory()", "private boolean canPullToNextChat()",
            "private void prepareNextChatPreview()",
            "private void finishNextChatGesture(boolean",
        ))
        drawable_methods = "\n".join(java_block(drawable, signature) for signature in (
            "private void cancelReleaseAnimation()", "public void runOnAnimationFinish(Runnable",
            "public void reset()",
        ))
        harness = """
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

class NextChatGestureTest {
    static int dp(int dp) { return dp; }
    static class View { void invalidate() {} }
    static class Animator {
        final List<AnimatorListenerAdapter> listeners = new ArrayList<>();
        void removeAllListeners() { listeners.clear(); }
        void cancel() { end(); }
        void end() {
            for (var listener : List.copyOf(listeners)) listener.onAnimationEnd(this);
        }
        void addListener(AnimatorListenerAdapter listener) { listeners.add(listener); }
        void setDuration(int duration) {}
        void setInterpolator(Object interpolator) {}
        void start() {}
    }
    static class AnimatorListenerAdapter { public void onAnimationEnd(Animator animation) {} }
    static class AnimatorSet extends Animator {
        void playTogether(Animator... animations) {}
        void playSequentially(Animator... animations) {}
    }
    static class ValueAnimator extends Animator {
        static ValueAnimator ofFloat(float from, float to) { return new ValueAnimator(); }
        void addUpdateListener(Consumer<ValueAnimator> update) {}
        float getAnimatedValue() { return 1f; }
        void setFloatValues(float from, float to) {}
        void setStartDelay(int delay) {}
    }
    static class CubicBezierInterpolator { static final Object DEFAULT = new Object(); }
    static class ChatListItemAnimator {
        static final int DEFAULT_DURATION = 200;
        static final Object DEFAULT_INTERPOLATOR = new Object();
    }
    static class ChatPullingDownDrawable {
        View fragmentView, parentView;
        AnimatorSet showReleaseAnimator;
        float lastProgress, swipeToReleaseProgress, bounceProgress, checkProgress;
        long lastShowingReleaseTime;
        boolean animateSwipeToRelease, animateCheck, emptyStub, prepared, classic, prefetched;
        ChatPullingDownDrawable(int account, View view, long dialog, int folder, int filter, long topic, Object theme) {
            fragmentView = view;
        }
        boolean animationIsRunning() { return classic; }
        void onAttach() {}
        void updateTopic() { prepared = true; }
        void updateDialog() { prepared = prefetched = true; }
        void updateDialog(Object channel) { updateDialog(); }
        void cancelPrefetch() { prefetched = false; }
        // DRAWABLE_METHODS
    }

    ChatPullingDownDrawable pullingDownDrawable;
    boolean openingNextChat, isTopic, sheetOpen, hideForwardEndReached;
    boolean[] forwardEndReached = {true, true};
    long mergeDialogId;
    int currentAccount, dialogFolderId, dialogFilterId, opened, retracts;
    long dialog_id;
    float pullingDownOffset;
    View fragmentView = new View();
    Object themeDelegate;
    List<Object> nextChannels;
    long getTopicId() { return 0; }
    boolean isLastFragment() { return true; }
    boolean hasShownSheet() { return sheetOpen; }
    static final int MODE_DEFAULT = 0;
    int chatMode = MODE_DEFAULT;
    boolean paused, finishing, isInsideContainer, scrimOptionsShown, selection;
    boolean isInPreviewMode() { return false; }
    boolean isReport() { return false; }
    boolean isInPollAddOptionMode() { return false; }
    boolean hasSelectedMessages() { return selection; }
    final ActionBar actionBar = new ActionBar();
    final ListView chatListView = new ListView();
    final Chat currentChat = new Chat();
    Object currentUser;
    static class ActionBar { boolean isSearchFieldVisible() { return false; } }
    static class ListView {
        boolean isFastScrollAnimationRunning() { return false; }
        boolean isMultiselect() { return false; }
    }
    static class Chat { boolean megagroup; }
    static class ChatObject { static boolean isChannel(Chat chat) { return true; } }
    static class UserObject { static boolean isBotForum(Object user) { return false; } }
    static class ChatsHelper {
        static boolean allowed = true;
        static ChatsHelper getInstance(int account) { return new ChatsHelper(); }
        boolean allowSwipeToNext(boolean topic) { return allowed; }
    }
    void animateToNextChat(ChatPullingDownDrawable target) {
        assert target.prepared;
        opened++;
    }
    ValueAnimator pullDownAnimator(float from, float to, int duration, Object interpolator) {
        return new ValueAnimator();
    }
    void startPullDownSettle(Animator animator) { retracts++; }
    final Hint animatorPullingDownContainerVisibility = new Hint();
    static class Hint { void setValue(boolean show, boolean animate) {} }
    // CHAT_METHODS

    public static void main(String[] args) {
        var chat = new NextChatGestureTest();
        chat.prepareNextChatPreview();
        chat.pullingDownOffset = 110;
        chat.finishNextChatGesture(true);
        assert chat.opened == 1 : "release must work before the first draw";
        chat.finishNextChatGesture(false);
        assert chat.opened == 1 && chat.retracts == 1 : "cancel never navigates";
        chat.pullingDownOffset = 109;
        chat.finishNextChatGesture(true);
        assert chat.opened == 1 && chat.retracts == 2 : "short pull retracts";

        chat.pullingDownOffset = 110;
        chat.sheetOpen = true;
        chat.finishNextChatGesture(true);
        assert chat.opened == 1 && chat.retracts == 3 : "dialogs block navigation";
        chat.sheetOpen = false;
        chat.selection = true;
        chat.finishNextChatGesture(true);
        assert chat.opened == 1 && chat.retracts == 4 : "selection blocks navigation";
        chat.selection = false;
        ChatsHelper.allowed = false;
        chat.finishNextChatGesture(true);
        assert chat.opened == 1 && chat.retracts == 5 : "the preference blocks navigation";
        ChatsHelper.allowed = true;
        chat.pullingDownDrawable.classic = true;
        chat.finishNextChatGesture(true);
        var drawable = chat.pullingDownDrawable;
        assert drawable.animateSwipeToRelease : "the next draw must not replace the completion animation";
        var cancelled = drawable.showReleaseAnimator;
        drawable.reset();
        cancelled.end();
        assert chat.opened == 1 && !drawable.prefetched : "reset cancels the callback and prefetch";
        chat.prepareNextChatPreview();
        chat.finishNextChatGesture(true);
        drawable.showReleaseAnimator.end();
        assert chat.opened == 2 && drawable.showReleaseAnimator == null;

        var paged = new NextChatGestureTest();
        paged.pullingDownOffset = 110;
        paged.prepareNextChatPreview();
        paged.forwardEndReached[0] = false;
        assert !paged.canPullToNextChat() : "main history is still loading newer messages";
        paged.finishNextChatGesture(true);
        assert paged.opened == 0 && paged.retracts == 1 : "release retracts on a loading row";

        paged.forwardEndReached[0] = true;
        paged.mergeDialogId = -1;
        paged.forwardEndReached[1] = false;
        assert !paged.canPullToNextChat() : "merged history is still loading newer messages";
        paged.finishNextChatGesture(true);
        assert paged.opened == 0 && paged.retracts == 2 : "merged loading row also retracts";

        paged.forwardEndReached[1] = true;
        assert paged.canPullToNextChat() : "loading completion enables the next real swipe";
        paged.finishNextChatGesture(true);
        assert paged.opened == 1 : "latest edge opens the next chat";

        paged.mergeDialogId = 0;
        paged.forwardEndReached[0] = false;
        paged.hideForwardEndReached = true;
        assert paged.canPullToNextChat() : "channels with intentionally hidden paging still allow the gesture";
        paged.finishNextChatGesture(true);
        assert paged.opened == 2;
    }
}
"""
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "NextChatGestureTest.java"
            path.write_text(harness.replace("// CHAT_METHODS", chat_methods)
                            .replace("// DRAWABLE_METHODS", drawable_methods))
            subprocess.run(["java", "-ea", str(path)], check=True)
