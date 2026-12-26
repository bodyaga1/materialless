import java.lang.ref.WeakReference;
import java.util.*;

public class QuickStickerLifecycleTest {
    static class Handler {
        final List<Runnable> queue = new ArrayList<>();
        void removeCallbacks(Runnable task) { queue.remove(task); }
        void postDelayed(Runnable task, long delay) { queue.add(task); }
    }
    static class Parent {boolean intercepted=true;void requestDisallowInterceptTouchEvent(boolean value){intercepted=value;}}
    static class View {
        interface OnTouchListener { boolean onTouch(View view, MotionEvent event); }
        final Parent parent = new Parent();
        Parent getParent() { return parent; }
    }
    static class MotionEvent {
        static final int ACTION_DOWN = 0, ACTION_UP = 1, ACTION_MOVE = 2,
                ACTION_CANCEL = 3, ACTION_POINTER_DOWN = 5, ACTION_POINTER_UP = 6;
        final int action, pointerCount;
        MotionEvent(int action) { this(action, action == ACTION_POINTER_DOWN || action == ACTION_POINTER_UP ? 2 : 1); }
        MotionEvent(int action, int pointerCount) { this.action = action; this.pointerCount = pointerCount; }
        int getActionMasked() { return action; }
        int getPointerCount() { return pointerCount; }
        float getRawX() { return 0; }
        float getRawY() { return 0; }
    }
    static class Activity {}
    static class ChatActivity {
        final Activity activity;
        ChatActivity() { this(new Activity()); }
        ChatActivity(Activity activity) { this.activity = activity; }
        Activity getParentActivity() { return activity; }
    }
    static class AndroidUtilities { static float density = 1f; }
    static class Animator {void removeAllUpdateListeners(){}void cancel(){}}
    static class Group {void removeAllViews(){}void removeView(Object view){}}
    static class Fan {
        int phase = PHASE_IN;
        ChatActivity chat;
        Activity activity;
        Animator anim = new Animator();
        Group overlay = new Group(), decor = new Group();
        View source = new View();
        List<Object> cards = new ArrayList<>(), live = new ArrayList<>();
    }
    static final int PHASE_IN = 0, PHASE_FOLD = 1, LONG_PRESS_MS = 450;
    static float downX, downY;
    static int selections;
    static boolean enabled() { return true; }
    static void begin(ChatActivity chat, View source) { fan = new Fan(); fan.source = source; fan.chat = chat; fan.activity = chat.getParentActivity(); }
    static void move(MotionEvent event) {}
    static void finish(MotionEvent event, boolean select) {
        if (select) selections++;
        fan.phase = PHASE_FOLD;
    }
    static final Handler handler=new Handler();
    static Runnable pending;
    static WeakReference<ChatActivity> pendingChat;
    static final WeakHashMap<ChatActivity, Boolean> blockedGestures = new WeakHashMap<>();
    static final WeakHashMap<Activity, Boolean> blockedActivities = new WeakHashMap<>();
    static Fan fan;
    // PRODUCTION_CANCEL
    // PRODUCTION_CLOSE
    // PRODUCTION_TOUCH

    static void checkMultiTouch(int pointerAction) {
        View source = new View();
        Touch touch = new Touch(new ChatActivity());
        touch.onTouch(source, new MotionEvent(MotionEvent.ACTION_DOWN));
        if (handler.queue.size() != 1) throw new AssertionError("Hold not queued");
        touch.onTouch(source, new MotionEvent(pointerAction));
        if (pending != null || !handler.queue.isEmpty()) throw new AssertionError("Second pointer left a delayed sticker hold");

        touch.onTouch(source, new MotionEvent(MotionEvent.ACTION_DOWN));
        handler.queue.remove(0).run();
        touch.onTouch(source, new MotionEvent(pointerAction));
        if (fan.phase != PHASE_FOLD) throw new AssertionError("Second pointer did not cancel the open fan");
        touch.onTouch(source, new MotionEvent(MotionEvent.ACTION_UP));
        if (selections != 0) throw new AssertionError("Release after a second pointer selected a sticker");
        close();
    }

    static void checkSplitTouch() {
        ChatActivity chat = new ChatActivity();
        ChatActivity other = new ChatActivity();
        View source = new View();
        Touch touch = new Touch(chat);
        MotionEvent down = new MotionEvent(MotionEvent.ACTION_DOWN);
        MotionEvent up = new MotionEvent(MotionEvent.ACTION_UP);
        MotionEvent secondPointer = new MotionEvent(MotionEvent.ACTION_POINTER_DOWN);
        onChatTouchEvent(chat, down);
        touch.onTouch(source, down);
        // The root observes a second finger sent by ViewGroup to an adjacent child.
        onChatTouchEvent(chat, secondPointer);
        if (pending != null || !handler.queue.isEmpty()) throw new AssertionError("Split pointer left queued sticker hold");
        touch.onTouch(source, up);
        // Reverse ordering: first pointer elsewhere, second pointer lands on the emoji button.
        onChatTouchEvent(chat, down);
        onChatTouchEvent(chat, secondPointer);
        touch.onTouch(source, down); // Android rewrites split ACTION_POINTER_DOWN to child ACTION_DOWN.
        if (pending != null || !handler.queue.isEmpty()) throw new AssertionError("Split second pointer started hold");
        touch.onTouch(source, up);

        onChatTouchEvent(chat, down);
        touch.onTouch(source, down);
        handler.queue.remove(0).run();
        onChatTouchEvent(other, secondPointer);
        if (fan.phase != PHASE_IN) throw new AssertionError("Different chat cancelled active fan");
        onChatTouchEvent(chat, secondPointer);
        if (fan.phase != PHASE_FOLD) throw new AssertionError("Split second pointer did not cancel fan");
        touch.onTouch(source, up);
        if (selections != 0) throw new AssertionError("Split pointer release sent a sticker");
        close();

        onChatTouchEvent(chat, down);
        touch.onTouch(source, down);
        onChatTouchEvent(other, secondPointer);
        if (pending == null || handler.queue.isEmpty()) throw new AssertionError("Different chat cancelled pending hold");
        handler.queue.remove(0).run();
        touch.onTouch(source, up);
        if (selections != 1) throw new AssertionError("New single-pointer gesture remained blocked");
        close();
        selections = 0;
    }

    static void checkSplitWindow() {
        Activity host = new Activity(), otherHost = new Activity();
        ChatActivity chat = new ChatActivity(host);
        View source = new View();
        Touch touch = new Touch(chat);
        MotionEvent down = new MotionEvent(MotionEvent.ACTION_DOWN);
        MotionEvent up = new MotionEvent(MotionEvent.ACTION_UP);
        MotionEvent secondPointer = new MotionEvent(MotionEvent.ACTION_POINTER_DOWN);
        // First finger in dialogs pane. Second finger enters chat pane:
        // the chat root receives a synthetic single-pointer ACTION_DOWN.
        onActivityTouchEvent(host, down);
        onActivityTouchEvent(host, secondPointer);
        onChatTouchEvent(chat, down);
        touch.onTouch(source, down);
        if (pending != null) throw new AssertionError("Cross-pane second pointer started hold");
        touch.onTouch(source, up);

        onActivityTouchEvent(host, down);
        onChatTouchEvent(chat, down);
        touch.onTouch(source, down);
        handler.queue.remove(0).run();
        onActivityTouchEvent(otherHost, secondPointer);
        if (fan.phase != PHASE_IN) throw new AssertionError("Other window cancelled fan");
        onActivityTouchEvent(host, secondPointer);
        if (fan.phase != PHASE_FOLD) throw new AssertionError("Cross-pane second pointer did not cancel");
        touch.onTouch(source, up);
        if (selections != 0) throw new AssertionError("Cross-pane second pointer sent sticker");
        close();
        onActivityTouchEvent(host, down);
        onChatTouchEvent(chat, down);
        touch.onTouch(source, down);
        handler.queue.remove(0).run();
        touch.onTouch(source, up);
        if (selections != 1) throw new AssertionError("New window single pointer stayed blocked");
        close();
        selections = 0;
    }

    public static void main(String[] args) {
        pending=()->{throw new AssertionError("Sticker fan reopened after chat pause");};handler.queue.add(pending);
        close();
        if(pending!=null||!handler.queue.isEmpty())throw new AssertionError("Closing chat did not cancel pending sticker hold");
        Fan previous=new Fan();fan=previous;close();
        if(previous.source.parent.intercepted)throw new AssertionError("Sticker fan left parent touch interception disabled");
        if(fan!=null)throw new AssertionError("Sticker fan remains active");
        close();
        checkMultiTouch(MotionEvent.ACTION_POINTER_DOWN);
        checkMultiTouch(MotionEvent.ACTION_POINTER_UP);
        checkSplitTouch();
        checkSplitWindow();

        View source = new View();
        Touch touch = new Touch(new ChatActivity());
        touch.onTouch(source, new MotionEvent(MotionEvent.ACTION_DOWN));
        handler.queue.remove(0).run();
        touch.onTouch(source, new MotionEvent(MotionEvent.ACTION_UP));
        if (selections != 1) throw new AssertionError("A normal one-finger release should still select");
        close();
        System.out.println("Quick sticker lifecycle: all checks passed");
    }
}
