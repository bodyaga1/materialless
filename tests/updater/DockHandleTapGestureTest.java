import java.util.ArrayList;
import java.util.List;

public class DockHandleTapGestureTest {
    // PRODUCTION_FIELDS
    final Object ctx = new Object();
    final ArrayList<LinearLayout> rows = new ArrayList<>();
    final ArrayList<String> sel = new ArrayList<>(List.of("chats", "contacts", "profile", "settings"));
    final ScrollView scroll = new ScrollView();
    final int cChip = 0;
    int clicks, moves, renders;

    static class View {
        final DockHandleTapGestureTest test;
        View(DockHandleTapGestureTest test) { this.test = test; }
        void performClick() { test.clicks++; }
        void setBackground(Object b) {}
        void setTranslationZ(float z) {}
        void setTranslationY(float y) {}
        Animator animate() { return new Animator(); }
    }
    static class LinearLayout extends View { LinearLayout(DockHandleTapGestureTest test) {super(test);} }
    static class Animator {
        void cancel() {}
        Animator translationY(float y) { return this; }
        Animator setDuration(int duration) { return this; }
        void start() {}
    }
    static class ScrollView {
        boolean disallowed;
        void requestDisallowInterceptTouchEvent(boolean disallowed) { this.disallowed = disallowed; }
    }
    static class MaterialMotion { static boolean enabled() { return true; } }
    static class FloatingDockConfig { static boolean bool(String key) { return true; } }
    static class MotionEvent {
        static final int ACTION_DOWN=0, ACTION_UP=1, ACTION_MOVE=2, ACTION_CANCEL=3,
                         ACTION_POINTER_DOWN=5, ACTION_POINTER_UP=6;
        final int action, count;
        final float rawX, rawY, offsetX, offsetY;
        final float[] rawHistory;
        MotionEvent(int action, float x, float y, int count) {
            this(action, x, y, count, 0, 0);
        }
        MotionEvent(int action, float x, float y, int count, float offsetX, float offsetY, float... rawHistory) {
            this.action=action; this.rawX=x; this.rawY=y; this.count=count;
            this.offsetX=offsetX; this.offsetY=offsetY; this.rawHistory=rawHistory;
            if(rawHistory.length % 2 != 0) throw new AssertionError("invalid history");
        }
        int getActionMasked() { return action; }
        float getRawX() { return rawX; }
        float getRawY() { return rawY; }
        float getX() { return rawX-offsetX; }
        float getY() { return rawY-offsetY; }
        int getHistorySize() { return rawHistory.length/2; }
        float getHistoricalX(int pos) { return rawHistory[pos*2]-offsetX; }
        float getHistoricalY(int pos) { return rawHistory[pos*2+1]-offsetY; }
        int getPointerCount() { return count; }
    }
    int dp(int d) { return d; }
    Object rr(int color,int radius) { return null; }
    void move(int from,int to) {
        moves++;
        sel.add(to, sel.remove(from));
    }
    void renderLater() { renders++; }
    // PRODUCTION_METHOD

    DockHandleTapGestureTest() {
        rowH = 52;
        for (String item : sel) rows.add(new LinearLayout(this));
    }
    void event(int action,int index,float x,float y,int count) {
        onHandle(rows.get(index), index, new MotionEvent(action,x,y,count));
    }
    void event(int action,float x,float y) { event(action,0,x,y,1); }
    void history(int action,float x,float y,float offsetX,float offsetY,float... rawHistory) {
        onHandle(rows.get(0),0,new MotionEvent(action,x,y,1,offsetX,offsetY,rawHistory));
    }
    void down() { event(MotionEvent.ACTION_DOWN,250,400); check(scroll.disallowed,"DOWN did not own gesture"); }
    void up() { event(MotionEvent.ACTION_UP,250,400); }
    static void check(boolean yes,String label) { if(!yes) throw new AssertionError(label); }
    void finished(int expectedClicks,int expectedMoves) {
        check(clicks==expectedClicks,"dialog clicks actual="+clicks+" expected="+expectedClicks);
        check(moves==expectedMoves,"moves actual="+moves+" expected="+expectedMoves);
        check(!scroll.disallowed,"parent interception not restored");
        check(dragIndex==-1,"gesture did not finish");
    }
    void run(String name) {
        switch(name) {
            case "tap": down(); up(); finished(1,0); break;
            case "wiggle": down(); event(MotionEvent.ACTION_MOVE,253,404);event(MotionEvent.ACTION_UP,251,402); finished(1,0);break;
            case "horizontal": down();event(MotionEvent.ACTION_MOVE,150,400);event(MotionEvent.ACTION_UP,150,400);finished(0,0);break;
            case "horizontal-return": down();event(MotionEvent.ACTION_MOVE,150,400);event(MotionEvent.ACTION_MOVE,250,400);up();finished(0,0);break;
            case "diagonal": down();event(MotionEvent.ACTION_MOVE,256,406);event(MotionEvent.ACTION_UP,256,406);finished(0,0);break;
            case "vertical-return": down();event(MotionEvent.ACTION_MOVE,250,504);event(MotionEvent.ACTION_MOVE,250,400);up();finished(0,0);check(sel.get(0).equals("chats"),"round trip reordered");break;
            case "up-displaced": down();event(MotionEvent.ACTION_UP,150,400);finished(0,0);break;
            case "up-diagonal": down();event(MotionEvent.ACTION_UP,256,406);finished(0,0);break;
            case "cancel": down();event(MotionEvent.ACTION_MOVE,250,504);event(MotionEvent.ACTION_CANCEL,250,504);finished(0,0);break;
            case "reorder": down();event(MotionEvent.ACTION_MOVE,250,504);event(MotionEvent.ACTION_UP,250,504);finished(0,1);check(sel.get(2).equals("chats"),"wrong reorder target");break;
            case "reorder-back": event(MotionEvent.ACTION_DOWN,3,250,556,1);event(MotionEvent.ACTION_MOVE,3,250,400,1);event(MotionEvent.ACTION_UP,3,250,400,1);finished(0,1);check(sel.get(0).equals("settings"),"wrong backwards reorder target");break;
            case "multi-pointer": down();event(MotionEvent.ACTION_POINTER_DOWN,0,250,400,2);event(MotionEvent.ACTION_POINTER_UP,0,250,400,2);up();finished(0,0);break;
            case "multi-pointer-handoff": down();event(MotionEvent.ACTION_POINTER_DOWN,0,250,400,2);event(MotionEvent.ACTION_POINTER_UP,0,250,400,2);event(MotionEvent.ACTION_MOVE,251,400);up();finished(0,0);break;
            case "stale-terminal": down();event(MotionEvent.ACTION_CANCEL,250,400);up();finished(0,0);down();up();finished(1,0);break;
            case "rebuild-terminal": down();dragIndex=-1;up();finished(0,0);down();up();finished(1,0);break;
            case "new-tap-after-drag": down();event(MotionEvent.ACTION_MOVE,150,400);event(MotionEvent.ACTION_UP,150,400);finished(0,0);down();up();finished(1,0);break;
            case "history-horizontal-return": down();history(MotionEvent.ACTION_MOVE,251,401,0,0,150,400);up();finished(0,0);break;
            case "history-raw-offset-return": down();history(MotionEvent.ACTION_MOVE,251,401,225,350,253,404,150,400,249,401);up();finished(0,0);break;
            case "history-raw-offset-within": down();history(MotionEvent.ACTION_MOVE,251,401,225,350,253,404,248,399);up();finished(1,0);break;
            case "history-diagonal-return": down();history(MotionEvent.ACTION_MOVE,250,400,225,350,256,406);up();finished(0,0);break;
            case "history-vertical-return": down();history(MotionEvent.ACTION_MOVE,251,401,225,350,250,504);up();finished(0,0);check(sel.get(0).equals("chats"),"historical sample reordered");break;
            case "history-final-up": down();history(MotionEvent.ACTION_UP,251,401,225,350,150,400);finished(0,0);break;
            case "history-final-up-within": down();history(MotionEvent.ACTION_UP,251,401,225,350,251,404,248,399);finished(1,0);break;
            case "keyboard": rows.get(0).performClick();finished(1,0);break;
            default: throw new AssertionError(name);
        }
    }
    public static void main(String[] args) { new DockHandleTapGestureTest().run(args[0]); }
}
