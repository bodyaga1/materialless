"""Exercise the actual Story control drawing branch with recorded Canvas operations."""
import shutil
import subprocess
from pathlib import Path

import pytest
from java_source import java_block

UI = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
SOURCE = UI / "Stories/PeerStoriesView.java"


@pytest.fixture(scope="module")
def harness(tmp_path_factory):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    source = SOURCE.read_text()
    draw = java_block(source, "protected boolean drawChild(Canvas canvas, View child, long drawingTime)", after="private final Path clipPath")
    # The unrelated emoji popup, story media, and likes layout use Android rendering APIs.
    # Keep the real branches under test and their unmodified control flow.
    draw = draw.split("} else if (chatActivityEnterView != null && chatActivityEnterView.isPopupView(child))")[0] + "}\nreturn super.drawChild(canvas, child, drawingTime);\n}"
    methods = "\n".join(java_block(source, signature) for signature in (
        "private boolean useMaterialStoryReply()",
        "protected float getCollapsedTextTranslationX(float leftPadding)",
    ))
    composer = (UI / "Components/ChatActivityEnterView.java").read_text()
    padding = java_block(composer, "public void setHorizontalPadding(float leftPadding, float rightPadding, float progress, boolean allowShare)")
    # The first stage of actual composer layout drives the real emoji control alpha.
    padding = padding.split("if (recordDeleteImageView != null)")[0] + "}"
    methods += "\n" + padding + "\n" + java_block(composer, "private void updateEmojiButtonParams()")
    # Actual source drives these alpha values, not the enclosing LinearLayout's alpha.
    start = source.index("shareButton.setAlpha(hideInterfaceAlpha * (1f - progressToDismissLocal) * (1f - outT));")
    end = source.index("\n\n", start)
    offsets = "void updateActionAlpha(float hideInterfaceAlpha, float progressToDismissLocal) {\n" + source[start:end] + "\n}"
    program = r"""
import java.util.ArrayList;
import java.util.List;

class StoryPlateHarness extends DrawHost {
    interface ViewParent {}
    static class View implements ViewParent {
        static final int VISIBLE = 0, GONE = 8, INVISIBLE = 4;
        float x, y, alpha = 1f;
        int width = 40, height = 40, visibility = VISIBLE;
        boolean enabled = true;
        List<View> children = new ArrayList<>();
        ViewParent parent;
        View(float x, float y) { this.x = x; this.y = y; }
        float getX() { return x; }
        float getY() { return y; }
        int getWidth() { return width; }
        int getHeight() { return height; }
        int getMeasuredWidth() { return width; }
        int getMeasuredHeight() { return height; }
        int getVisibility() { return visibility; }
        float getAlpha() { return alpha; }
        void setAlpha(float alpha) { this.alpha = alpha; }
        boolean isEnabled() { return enabled; }
        static class LayoutParams { int width=40; }
        LayoutParams getLayoutParams() { return new LayoutParams(); }
        int getChildCount() { return children.size(); }
        View getChildAt(int i) { return children.get(i); }
        float getScrollY() { return 0; }
        ViewParent getParent() { return parent; }
        void setTranslationX(float x) { this.x = x; }
        void setScaleX(float scale) {}
        void setScaleY(float scale) {}
    }
    static class EditTextCaption extends View {
        EditTextCaption() { super(52, 0); }
        int getTop() { return 0; }
        int getPaddingTop() { return 9; }
        int getPaddingBottom() { return 10; }
        void setTranslationY(float y) { this.y = y; }
    }
    static class Composer extends View {
        final EditTextCaption edit = new EditTextCaption();
        Composer() { super(0, 100); width = 320; height = 50; edit.parent = this; }
        int getAnimatedTop() { return 0; }
        EditTextCaption getEditField() { return edit; }
    }
    static class Paint {
        int alpha = 255;
        void setColor(int color) { alpha = color >>> 24; }
        void setAlpha(int value) { alpha = value; }
    }
    record Circle(float x, float y, float radius, int alpha) {}
    record Rect(float left, float top, float right, float bottom, float radius, int alpha) {}
    static class RectF {
        float left, top, right, bottom;
        void set(float l, float t, float r, float b) { left=l; top=t; right=r; bottom=b; }
        float centerY() { return (top + bottom) / 2f; }
    }
    static class Canvas {
        List<Circle> circles = new ArrayList<>();
        List<Rect> rectangles = new ArrayList<>();
        Rect clip;
        void save() {}
        void restore() {}
        void clipRect(float l, float t, float r, float b) { clip = new Rect(l,t,r,b,0,0); }
        void clipRect(RectF r) { clipRect(r.left,r.top,r.right,r.bottom); }
        void drawCircle(float x,float y,float radius,Paint p) { circles.add(new Circle(x,y,radius,p.alpha)); }
        void drawRoundRect(RectF r,float rx,float ry,Paint p) { rectangles.add(new Rect(r.left,r.top,r.right,r.bottom,rx,p.alpha)); }
        void drawRect(float l,float t,float r,float b,Paint p) {} // Story dim, not a control.
    }
    static class Background {
        void setBounds(int l, int t, int r, int b) {}
        void setRadius(float radius) {}
        void setAlpha(int alpha) {}
        void draw(Canvas canvas) {}
    }
    static class SharedResources {
        final Paint dimPaint = new Paint();
        final RectF rect1 = new RectF(), rect2 = new RectF(), finalRect = new RectF();
    }
    static class BuiltInFeatures {
        static boolean redesign = true;
        static boolean redesignsEnabled() { return redesign; }
    }
    static class Theme {
        static final int key_chat_messagePanelBackground = 1, key_windowBackgroundWhiteValueText = 2;
        static int getColor(int key, Object provider) { return 0xff20242a; }
        static int getColor(int key) { return 0xff20242a; }
    }
    static class ColorUtils {
        static int blendARGB(int a,int b,float f) { return a; }
    }
    static class AndroidUtilities {
        static float lerp(float a,float b,float p) { return a + (b-a)*p; }
        static void lerp(RectF a, RectF b,float p,RectF r) { r.set(lerp(a.left,b.left,p),lerp(a.top,b.top,p),lerp(a.right,b.right,p),lerp(a.bottom,b.bottom,p)); }
    }
    static class ChatInputViewsContainer { static final float INPUT_BUBBLE_RADIUS=22; }
    static class Story { boolean isLive; }
    final Story currentStory = new Story();
    final Composer chatActivityEnterView = new Composer();
    final SharedResources sharedResources = new SharedResources();
    final Paint storyReplySurface = new Paint(), inputBackgroundPaint = new Paint();
    final Background inputFieldBackground = null;
    final View mentionContainer = new View(0,0);
    final View emojiButton = new View(2,0);
    float emojiButtonPaddingAlpha, emojiButtonPaddingScale, messageTextPaddingTranslationX;
    float emojiButtonAlpha=1f, emojiButtonScale=1f, dictationButtonsHidden, dictationEmojiShown;
    final View bottomActionsLinearLayout = new View(100, 200);
    final View shareButton = new View(0,0), likeButtonContainer = new View(40,0), repostButtonContainer = new View(80,0);
    Object resourcesProvider;
    long dialogId = 42;
    float progressToKeyboard, progressToDismiss, outT;
    boolean allowShare, allowRepost, isChannel, isSelf;
    View muteButton;
    static final int SHARE_BUTTON_OFFSET = 46;
    static float dp(float n) { return n; }
    static float lerp(float a,float b,float p) { return AndroidUtilities.lerp(a,b,p); }
    float getMeasuredWidth() { return 320; }
    float getMeasuredHeight() { return 640; }
    float getHideInterfaceAlpha() { return 1f; }
    // Vertical text alignment is unchanged and does not affect the plate/clip geometry.
    float collapsedReplyTextOffset(EditTextCaption field,float centerY) { return centerY-120; }
    StoryPlateHarness() {
        bottomActionsLinearLayout.children.add(shareButton);
        bottomActionsLinearLayout.children.add(likeButtonContainer);
        bottomActionsLinearLayout.children.add(repostButtonContainer);
    }
    METHODS
    OFFSETS
    DRAW
    static void same(Object expected,Object actual,String stage) {
        if (!expected.equals(actual)) throw new AssertionError(stage+": expected "+expected+", got "+actual);
    }
    void checkActionFade() {
        bottomActionsLinearLayout.alpha = .8f;
        outT=.2f;
        updateActionAlpha(.5f,.25f);
        repostButtonContainer.alpha = 0;
        Canvas c=new Canvas();
        drawChild(c,bottomActionsLinearLayout,0);
        int actualAlpha=(int)(255*bottomActionsLinearLayout.alpha*shareButton.alpha);
        same(List.of(new Circle(120,220,20,actualAlpha),new Circle(160,220,20,actualAlpha)),c.circles,"Action-local fade composited with enclosing layout");
        shareButton.visibility=View.INVISIBLE;
        likeButtonContainer.alpha=0;
        c=new Canvas();
        drawChild(c,bottomActionsLinearLayout,0);
        same(List.of(),c.circles,"Hidden controls have no plate");
    }
    void checkReusedComposer() {
        chatActivityEnterView.visibility=View.GONE;
        Canvas c=new Canvas();
        drawChild(c,bottomActionsLinearLayout,0);
        same(List.of(),c.circles,"Recycled self/service/unsupported story has no material reply decoration");
        chatActivityEnterView.visibility=View.VISIBLE;
        isSelf=true;
        c=new Canvas(); drawChild(c,bottomActionsLinearLayout,0);
        same(List.of(),c.circles,"Self live to ordinary story cannot reuse a stale visible composer");
        isSelf=false;
        c=new Canvas(); drawChild(c,bottomActionsLinearLayout,0);
        same(3,c.circles.size(),"Other user with visible enabled composer still gets action plates");
        chatActivityEnterView.enabled=false;
        c=new Canvas(); drawChild(c,bottomActionsLinearLayout,0);
        same(List.of(),c.circles,"Blocked reply");
        chatActivityEnterView.enabled=true;
        currentStory.isLive=true;
        c=new Canvas(); drawChild(c,bottomActionsLinearLayout,0);
        same(List.of(),c.circles,"Live story");
        currentStory.isLive=false;
        BuiltInFeatures.redesign=false;
        c=new Canvas(); drawChild(c,bottomActionsLinearLayout,0);
        same(List.of(),c.circles,"Classic style");
        BuiltInFeatures.redesign=true;
    }
    void checkCollapsedComposer() {
        // Run the real composer sizing/alpha methods: p=0 hides the actual emoji icon.
        setHorizontalPadding(-10,-50,0,true);
        same(0f,emojiButton.alpha,"Collapsed emoji hidden by the actual composer");
        Canvas c=new Canvas();
        drawChild(c,chatActivityEnterView,0);
        same(List.of(),c.circles,"Collapsed composer must not draw an empty button");
        same(List.of(new Rect(10,104,270,148,22,255)),c.rectangles,"Full reply pill");
        same(new Rect(10,104,270,148,0,0),c.clip,"No fake gap or clipped reply text");
        same(0f,getCollapsedTextTranslationX(-10),"Single-pillar text alignment");
        progressToKeyboard=.25f;
        setHorizontalPadding(-10,-50,progressToKeyboard,true);
        same(.25f,emojiButton.alpha,"Emoji fades into the expanded composer");
        c=new Canvas(); drawChild(c,chatActivityEnterView,0);
        same(List.of(),c.circles,"No detached decorative hole during keyboard transition");
        same(c.rectangles.get(0).left,c.clip.left,"Clip follows interpolated reply pill");
        progressToKeyboard=1;
        setHorizontalPadding(-10,-50,progressToKeyboard,true);
        same(1f,emojiButton.alpha,"Expanded emoji remains visible");
        c=new Canvas(); drawChild(c,chatActivityEnterView,0);
        same(List.of(),c.circles,"Expanded composer keeps existing controls");
        same(0f,c.rectangles.get(0).left,"Expanded composer covers full input surface");
    }
    public static void main(String[] args) {
        StoryPlateHarness t=new StoryPlateHarness();
        switch (args[0]) {
            case "fade" -> t.checkActionFade();
            case "reuse" -> t.checkReusedComposer();
            case "reply" -> t.checkCollapsedComposer();
        }
    }
}
class DrawHost {
    protected boolean drawChild(StoryPlateHarness.Canvas c,StoryPlateHarness.View v,long time) { return true; }
    protected float getCollapsedTextTranslationX(float leftPadding) { return -leftPadding - 40; }
}
""".replace("METHODS", methods).replace("OFFSETS", offsets).replace("DRAW", draw)
    tmp = tmp_path_factory.mktemp("story_plates")
    path = tmp / "StoryPlateHarness.java"
    path.write_text(program)
    subprocess.run(["javac", "-d", str(tmp), str(path)], check=True)
    return tmp


@pytest.mark.parametrize("scenario", ["fade", "reuse", "reply"])
def test_material_story_reply_plates(harness, scenario):
    subprocess.run(["java", "-cp", str(harness), "StoryPlateHarness", scenario], check=True)
