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
        "boolean useMaterialStoryLayout()",
        "private boolean useMaterialStoryActions()",
        "private boolean useMaterialStoryReply()",
        "private boolean useMaterialReplyMorph()",
        "private boolean showMaterialCollapsedReply()",
        "private int materialActionsWidth()",
        "private void createMaterialReplyView()",
        "private void updateMaterialReplyMorph()",
        "private static int materialStoryHeightForReply(",
        "private static int materialCardTop(",
        "int getStoryMediaTop()",
        "int getStoryMediaBottom()",
        "private static float replyFade(",
        "private void applyMaterialStoryGeometry(",
        "int getStoryCornerRadius()",
        "private float getHideInterfaceAlpha()",
        "protected float getCollapsedTextTranslationX(float leftPadding)",
    ))
    composer = (UI / "Components/ChatActivityEnterView.java").read_text()
    padding = java_block(composer, "public void setHorizontalPadding(float leftPadding, float rightPadding, float progress, boolean allowShare)")
    # The first stage of actual composer layout drives the real emoji control alpha.
    padding = padding.split("if (recordDeleteImageView != null)")[0] + "}"
    methods += "\n" + padding + "\n" + java_block(composer, "private void updateEmojiButtonParams()")
    hint_accessor = java_block(composer, "public CharSequence getStoryReplyHint()")
    # Keep the actual user actions and touch arbitration in the harness, not a reimplementation.
    touch = java_block(source, "public boolean dispatchTouchEvent(MotionEvent ev)", after="public boolean sendMessage()")
    methods += "\n" + touch.split("if (!isEnabled())")[0] + "return super.dispatchTouchEvent(ev); }"
    dispatch_draw = java_block(source, "protected void dispatchDraw(Canvas canvas)", after="private void showUserViewsDialog()")
    methods += "\n" + dispatch_draw.split("if (isChannel && reactionsCounter")[0] + "super.dispatchDraw(canvas); }"
    # Actual source drives these alpha values, not the enclosing LinearLayout's alpha.
    start = source.index("shareButton.setAlpha(hideInterfaceAlpha * (1f - progressToDismissLocal) * (1f - outT));")
    end = source.index("\n\n", start)
    offsets = "void updateActionAlpha(float hideInterfaceAlpha, float progressToDismissLocal) {\n" + source[start:end] + "\n}"
    program = r"""
import java.util.Objects;
import java.util.ArrayList;
import java.util.List;

class StoryPlateHarness extends DrawHost {
    interface ViewParent {}
    interface Click { void accept(View view); }
    static class Context {}
    static class MotionEvent {}
    static class Gravity {
        static final int TOP=1, LEFT=2, CENTER_VERTICAL=4, FILL=8, CENTER=16;
    }
    static class LayoutParams {
        int width=40, height=40, gravity, topMargin, leftMargin, rightMargin;
    }
    static class LayoutTransition {}
    static class LinearLayout {
        static class LayoutParams extends StoryPlateHarness.LayoutParams {}
    }
    static class View implements ViewParent {
        static final int VISIBLE=0, GONE=8, INVISIBLE=4, LAYOUT_DIRECTION_RTL=1;
        static final int IMPORTANT_FOR_ACCESSIBILITY_AUTO=0, IMPORTANT_FOR_ACCESSIBILITY_YES=1,
            IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS=4;
        final LayoutParams lp = new LinearLayout.LayoutParams();
        float x, y, tx, ty, alpha=1f, scaleX=1f, scaleY=1f;
        int width=40, height=40, visibility=VISIBLE, accessibility=IMPORTANT_FOR_ACCESSIBILITY_AUTO, layoutDirection;
        boolean enabled=true, clickable;
        Click click;
        Background background;
        LayoutTransition transition;
        LayoutTransition getLayoutTransition(){return transition;}
        void setLayoutTransition(LayoutTransition value){transition=value;}
        List<View> children = new ArrayList<>();
        ViewParent parent;
        View(float x, float y) { this.x=x; this.y=y; }
        float getX() { return x+tx; }
        float getY() { return y+ty; }
        int getLeft() { return (int)x; }
        int getRight() { return getLeft()+width; }
        int getTop() { return (int)y; }
        int getHeight() { return height; }
        int getWidth() { return width; }
        int getMeasuredWidth() { return width; }
        int getMeasuredHeight() { return height; }
        int getVisibility() { return visibility; }
        int getLayoutDirection() { return layoutDirection; }
        void setVisibility(int value) { visibility=value; }
        float getAlpha() { return alpha; }
        void setAlpha(float value) { alpha=value; }
        boolean isEnabled() { return enabled; }
        void setClickable(boolean value) { clickable=value; }
        void setOnClickListener(Click listener) { click=listener; clickable=true; }
        void tap() { if (visibleToAccessibility() && clickable && enabled && click != null) click.accept(this); }
        boolean visibleToAccessibility() { return visibility==VISIBLE && accessibility!=IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS; }
        void setImportantForAccessibility(int value) { accessibility=value; }
        int getImportantForAccessibility() { return accessibility; }
        LayoutParams getLayoutParams() { return lp; }
        int getChildCount() { return children.size(); }
        View getChildAt(int i) { return children.get(i); }
        float getScrollY() { return 0; }
        ViewParent getParent() { return parent; }
        void setTranslationX(float x) { this.tx=x; }
        void setTranslationY(float y) { ty=y; }
        void setScaleX(float scale) { scaleX=scale; }
        void setScaleY(float scale) { scaleY=scale; }
        void setPadding(int l,int t,int r,int b) {}
        void setBackground(Background drawable) { background=drawable; }
        void invalidateOutline() {}
        void setClipToOutline(boolean clip) {}
        void invalidate() {}
        void addView(View child,LayoutParams params) { children.add(child); child.parent=this; child.lp.width=params.width; child.lp.height=params.height; child.lp.gravity=params.gravity; child.lp.leftMargin=params.leftMargin; child.lp.rightMargin=params.rightMargin; }
    }
    static class FrameLayout extends View { FrameLayout(Context ignored) { super(0,0); } }
    static class ImageView extends View {
        enum ScaleType { CENTER }
        ImageView(Context ignored) { super(0,0); }
        void setImageResource(int id) {}
        void setColorFilter(int color,PorterDuff.Mode mode) {}
        void setScaleType(ScaleType type) {}
        void setContentDescription(CharSequence text) {}
    }
    static class TextView extends View {
        CharSequence text;
        TextUtils.TruncateAt ellipsize;
        TextView(Context ignored) { super(0,0); }
        void setTextColor(int color) {}
        void setTextSize(int unit,int size) {}
        void setGravity(int gravity) {}
        void setSingleLine(boolean value) {}
        void setEllipsize(TextUtils.TruncateAt position) {ellipsize=position;}
        void setText(CharSequence text) { this.text=text; }
        CharSequence getText() { return text; }
    }
    static class TextUtils {
        enum TruncateAt { END, MIDDLE }
        static boolean isEmpty(CharSequence text) { return text==null || text.length()==0; }
        static boolean equals(CharSequence a,CharSequence b) { return Objects.equals(a,b); }
        static CharSequence concat(CharSequence... values){StringBuilder b=new StringBuilder();for(CharSequence value:values)b.append(value);return b.toString();}
    }
    static class TypedValue { static final int COMPLEX_UNIT_SP=2; }
    static class PorterDuff { enum Mode { SRC_IN } }
    static class LayoutHelper {
        static final int MATCH_PARENT=-1;
        static LayoutParams createFrame(int w,int h,int g,int... margins) { LayoutParams p=new LayoutParams();p.width=w;p.height=h;p.gravity=g;if(margins.length==4){p.leftMargin=margins[0];p.rightMargin=margins[2];}return p; }
    }
    static class R {
        static class drawable { static final int msg_input_attach2=1; }
        static class string { static final int AttachMenu=1, Reply=2; }
    }
    static class EditTextCaption extends View {
        boolean focused;
        EditTextCaption() { super(52,0); }
        int getPaddingTop() { return 9; }
        int getPaddingBottom() { return 10; }
        void requestFocus() { focused=true; }
    }
    static class Composer extends View {
        final EditTextCaption edit = new EditTextCaption();
        boolean popup, waiting, seekbar, keyboardRequested;
        CharSequence draft, overrideHint, overrideHint2;
        NATIVE_HINT_ACCESSOR
        Composer() { super(8,520); width=304; height=50; edit.parent=this; }
        int getAnimatedTop() { return 0; }
        EditTextCaption getEditField() { return edit; }
        CharSequence getFieldText() { return draft; }
        boolean isPopupShowing() { return popup; }
        boolean isWaitingForKeyboard() { return waiting; }
        boolean seekbarVisible() { return seekbar; }
        void openKeyboard() { keyboardRequested=true; waiting=true; }
    }
    static class Reactions extends View {
        int resets;
        Reactions() { super(0,0); height=52; alpha=0; visibility=INVISIBLE; }
        void reset() { resets++; }
    }
    static class Header extends View {
        Header() { super(0,0); }
        void setMaterialGeometry(boolean use) {}
    }
    static class StoriesLikeButton extends View {
        int outlineColor;
        StoriesLikeButton() { super(0,0); }
        void setMaterialOutlineColor(int color) { outlineColor=color; }
    }
    static class Outline { int radiusInDp; }
    static class Value {
        float value;
        float get() { return value; }
    }
    static class Viewer {
        float swipeToReplyProgress, selfViews;
        float getProgressToSelfViews() { return selfViews; }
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
        float height() { return bottom-top; }
    }
    static class Canvas {
        List<Circle> circles = new ArrayList<>();
        List<Rect> rectangles = new ArrayList<>();
        Rect clip;
        List<View> nativeDraws = new ArrayList<>();
        void save() {}
        void restore() {}
        void clipRect(float l, float t, float r, float b) { clip = new Rect(l,t,r,b,0,0); }
        void clipRect(RectF r) { clipRect(r.left,r.top,r.right,r.bottom); }
        void drawCircle(float x,float y,float radius,Paint p) { circles.add(new Circle(x,y,radius,p.alpha)); }
        void drawRoundRect(RectF r,float rx,float ry,Paint p) { rectangles.add(new Rect(r.left,r.top,r.right,r.bottom,rx,p.alpha)); }
        void drawRect(float l,float t,float r,float b,Paint p) {} // Story dim, not a control.
    }
    static class Background {
        final int color;
        final float radius;
        Background(int color,float radius) { this.color=color; this.radius=radius; }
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
        static int multAlpha(int color,float alpha) { return color; }
        static Background createSimpleSelectorRoundRectDrawable(int radius,int color,int pressed) {
            return new Background(color,radius);
        }
    }
    static class app {
        static class exteraless {
            static class settingslist {
                static class ExpressiveStyle {
                    static int mix(int a,int b,float progress) { return a; }
                    static int ink(int color) { return 0xff101010; }
                }
            }
        }
    }
    static class Color { static final int TRANSPARENT=0; }
    static class MathUtils { static float clamp(float x,float min,float max) { return Math.max(min,Math.min(x,max)); } }
    static class ColorUtils {
        static int blendARGB(int a,int b,float f) { return a; }
    }
    static class AndroidUtilities {
        static class DisplaySize { int x=320, y=640; }
        static final DisplaySize displaySize = new DisplaySize();
        static float lerp(float a,float b,float p) { return a + (b-a)*p; }
        static void lerp(RectF a, RectF b,float p,RectF r) { r.set(lerp(a.left,b.left,p),lerp(a.top,b.top,p),lerp(a.right,b.right,p),lerp(a.bottom,b.bottom,p)); }
    }
    static class ChatInputViewsContainer { static final float INPUT_BUBBLE_RADIUS=22; }
    static class Story { boolean isLive; }
    Story currentStory = new Story();
    Composer chatActivityEnterView = new Composer();
    final SharedResources sharedResources = new SharedResources();
    final Paint storyReplySurface = new Paint(), inputBackgroundPaint = new Paint();
    final Background inputFieldBackground = null;
    final View mentionContainer = new View(0,0);
    final View emojiButton = new View(2,0);
    float emojiButtonPaddingAlpha, emojiButtonPaddingScale, messageTextPaddingTranslationX;
    float emojiButtonAlpha=1f, emojiButtonScale=1f, dictationButtonsHidden, dictationEmojiShown;
    final LayoutTransition bottomActionsTransition = new LayoutTransition();
    final View bottomActionsLinearLayout = new View(100,560);
    final View shareButton = new View(0,0), likeButtonContainer = new View(40,0), repostButtonContainer = new View(80,0);
    final StoriesLikeButton likeIcon = new StoriesLikeButton();
    final Viewer storyViewer = new Viewer();
    final Reactions reactionsContainerLayout = new Reactions();
    final View storyContainer = new View(8,4), storyAreasView = new View(8,4);
    final Header headerView = new Header();
    final View optionsIconView = new View(0,0), privacyButton = new View(0,0), muteIconContainer = new View(0,0),
        storyCaptionView = new View(0,0), pipIconView = new View(0,0), topBulletinContainer = new View(0,0);
    final Outline outlineProvider = new Outline();
    static class Receiver { void setAspectFit(boolean fit) {} }
    final Receiver imageReceiver = new Receiver();
    final Value progressToHideInterface = new Value(), progressToRecording = new Value(),
        progressToStickerExpanded = new Value(), progressToTextA = new Value();
    static class Tones {
        int surface=0xff20242a, text=0xfff0f0f0, secondary=0xffdadada, primary=0xffaabbcc;
    }
    final Tones storyTones = new Tones();
    FrameLayout materialReplyView;
    ImageView materialReplyAttach;
    TextView materialReplyLabel;
    final RectF materialReplyBounds = new RectF(), materialReplyClosedBounds = new RectF(), materialReplyOpenBounds = new RectF();
    int materialReplyAccessibility, materialStoryHeight, starsPriceBlocked, animatingKeyboardHeight, attachOpens, invalidates;
    Object resourcesProvider;
    long dialogId = 42;
    float progressToKeyboard, materialKeyboardProgress, progressToDismiss, outT;
    boolean allowShare=true, allowRepost, isChannel, isSelf, isRecording, stealthModeIsActive, keyboardVisible,
        botsPreview, materialActionsApplied, materialReplyMorphApplied, materialLayoutApplied, forceUpdateOffsets;
    View muteButton;
    static final int SHARE_BUTTON_OFFSET = 46;
    static int dp(int n) { return n; }
    static float dp(float n) { return n; }
    static float lerp(float a,float b,float p) { return AndroidUtilities.lerp(a,b,p); }
    int getMeasuredWidth() { return 320; }
    int getMeasuredHeight() { return 640; }
    boolean isBotsPreview() { return botsPreview; }
    Context getContext() { return new Context(); }
    String getString(int resource) { return resource==R.string.Reply ? "Reply" : "Attach"; }
    void addView(View child,LayoutParams lp) {}
    void openAttachMenu() { attachOpens++; }
    void invalidate() { invalidates++; }
    void updateViewOffsets() {} // Android layout provides offsets, explicitly supplied by setKeyboard.
    float collapsedReplyTextOffset(EditTextCaption field,float centerY) { return centerY-120; }
    StoryPlateHarness() {
        chatActivityEnterView.accessibility=View.IMPORTANT_FOR_ACCESSIBILITY_YES;
        bottomActionsLinearLayout.setLayoutTransition(bottomActionsTransition);
        likeButtonContainer.children.add(likeIcon);
        bottomActionsLinearLayout.children.add(shareButton);
        bottomActionsLinearLayout.children.add(likeButtonContainer);
        bottomActionsLinearLayout.children.add(repostButtonContainer);
        storyContainer.height=532;
        createMaterialReplyView();
        materialReplyView.x=8;
        materialReplyView.y=560;
        materialReplyView.height=56;
        setKeyboard(0);
    }
    void setKeyboard(float progress) {
        progressToKeyboard=materialKeyboardProgress=progress;
        keyboardVisible=progress>0;
        // Real onMeasure reserves both 64dp action slots; updateViewOffsets positions the editor.
        applyMaterialStoryGeometry(useMaterialStoryLayout(),useMaterialStoryActions());
        materialReplyView.width=getMeasuredWidth()-16-materialActionsWidth();
        animatingKeyboardHeight=Math.round(160*progress);
        chatActivityEnterView.y=566-animatingKeyboardHeight+12*progress;
        setHorizontalPadding(-10,-(10+materialActionsWidth()),progress,true);
    }
    METHODS
    OFFSETS
    DRAW
    static void same(Object expected,Object actual,String stage) {
        if (!Objects.equals(expected,actual)) throw new AssertionError(stage+": expected "+expected+", got "+actual);
    }
    static void near(float expected,float actual,String stage) {
        if(Math.abs(expected-actual)>.0001f) throw new AssertionError(stage+": "+expected+" != "+actual);
    }
    Canvas render() {
        Canvas c=new Canvas();
        dispatchDraw(c);
        return c;
    }
    void checkActionFade() {
        updateActionAlpha(.5f,.25f);
        near(.375f,shareButton.alpha,"Share action alpha");
        near(.375f,likeButtonContainer.alpha,"Like action alpha");
        near(.375f,repostButtonContainer.alpha,"Repost action alpha");
        setKeyboard(.35f);
        progressToHideInterface.value=.5f;
        progressToDismiss=.25f;
        outT=.2f;
        updateActionAlpha(.5f,.25f);
        Canvas c=render();
        near(.3f,shareButton.alpha,"Current action uses interface, dismiss and story-out fades");
        near(.3f,likeButtonContainer.alpha,"Like has the same fade");
        near(.6f,bottomActionsLinearLayout.alpha,"Current parent fades actions over the keyboard");
        near(.6f*.3f,bottomActionsLinearLayout.alpha*shareButton.alpha,"Combined rendered action fade");
        same(56,shareButton.lp.width,"Material share size");
        same(storyTones.primary,likeButtonContainer.background.color,"Native like surface");
        same(0xff101010,likeIcon.outlineColor,"Material like keeps a contrasting icon");
        same(List.of(),c.circles,"Material action buttons own their backgrounds, with no second plate");
        same(1,c.rectangles.size(),"One capsule behind the morph");
        same(76,c.rectangles.get(0).alpha,"Capsule uses the same interface fade");
        setKeyboard(1f);
        render();
        near(0,bottomActionsLinearLayout.alpha,"Actions fully hidden with keyboard open");
        same(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS,bottomActionsLinearLayout.accessibility,"No hidden action accessibility targets");

        // A re-measure can lag one frame after a story is reused. Keep the legacy draw path covered.
        materialActionsApplied=false;
        bottomActionsLinearLayout.alpha=.8f;
        bottomActionsLinearLayout.ty=0;
        repostButtonContainer.alpha=0;
        c=new Canvas();
        drawChild(c,bottomActionsLinearLayout,0);
        int alpha=(int)(255*.8f*.3f);
        same(List.of(new Circle(120,580,20,alpha),new Circle(160,580,20,alpha)),c.circles,"Fallback action-local and parent alpha composite");
        shareButton.visibility=View.INVISIBLE;
        likeButtonContainer.alpha=0;
        c=new Canvas();
        drawChild(c,bottomActionsLinearLayout,0);
        same(List.of(),c.circles,"Hidden fallback controls have no plate");
    }
    void checkReusedComposer() {
        setKeyboard(.8f);
        render();
        same(true,materialReplyMorphApplied,"Portrait user story starts in the morph");
        same(true,materialStoryHeight>0,"Media card is shortened for the keyboard");
        same(false,materialReplyView.clickable,"Moving placeholder is not clickable");
        chatActivityEnterView.visibility=View.GONE;
        render();
        same(false,materialReplyMorphApplied,"Recycled invisible composer exits morph");
        same(View.INVISIBLE,materialReplyView.visibility,"No inherited reply placeholder");
        same(false,materialReplyAttach.clickable,"Recycled attachment is not clickable");
        same(View.IMPORTANT_FOR_ACCESSIBILITY_YES,chatActivityEnterView.accessibility,"Restore original composer accessibility");
        same(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO,bottomActionsLinearLayout.accessibility,"Restore action accessibility");
        near(1,bottomActionsLinearLayout.alpha,"Restore action alpha");
        near(0,bottomActionsLinearLayout.ty,"Restore action position");
        same(0,materialStoryHeight,"Release shrunken media layout");
        same(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO,storyAreasView.accessibility,"Restore media accessibility");
        same(true,forceUpdateOffsets,"Schedule normal composer offsets after restoring the old layout");
        same(true,invalidates>0,"A second frame is requested");
        chatActivityEnterView.visibility=View.VISIBLE;
        setKeyboard(0);
        render();
        same(true,materialReplyView.clickable,"The same composer can be reused on a supported story");

        Runnable[] disable={
            () -> isSelf=true, () -> chatActivityEnterView.enabled=false, () -> currentStory.isLive=true,
            () -> BuiltInFeatures.redesign=false, () -> botsPreview=true, () -> dialogId=-42,
            () -> AndroidUtilities.displaySize.y=320, () -> isRecording=true,
            () -> chatActivityEnterView.seekbar=true
        };
        Runnable[] enable={
            () -> isSelf=false, () -> chatActivityEnterView.enabled=true, () -> currentStory.isLive=false,
            () -> BuiltInFeatures.redesign=true, () -> botsPreview=false, () -> dialogId=42,
            () -> AndroidUtilities.displaySize.y=640, () -> isRecording=false,
            () -> chatActivityEnterView.seekbar=false
        };
        for(int i=0;i<disable.length;i++) {
            disable[i].run();
            setKeyboard(0);
            Canvas c=render();
            same(false,materialReplyMorphApplied,"Morph disabled for unsupported state "+i);
            same(false,materialReplyView.clickable,"No stale placeholder target "+i);
            same(false,materialReplyAttach.clickable,"No stale attach target "+i);
            same(View.INVISIBLE,materialReplyView.visibility,"Placeholder hidden "+i);
            same(List.of(),c.circles,"No stale action plates "+i);
            if(i<=6 && i!=1) same(0,likeIcon.outlineColor,"Native like styling restored "+i);
            else same(0xff101010,likeIcon.outlineColor,"Keep Material action styling when only reply is blocked "+i);
            enable[i].run();
            setKeyboard(0);
            render();
            same(true,materialReplyView.clickable,"Re-enters material mode after reuse "+i);
        }
    }
    void checkCollapsedComposer() {
        same(56,materialReplyAttach.lp.width,"Attachment has a full 56dp hit area");
        same(true,materialReplyLabel.lp.leftMargin>=materialReplyAttach.lp.width+4,"Text begins past attachment hit target");
        same(12,materialReplyLabel.lp.rightMargin,"Text has trailing padding");
        chatActivityEnterView.draft="Unsent draft";
        Canvas c=render();
        same("Unsent draft",materialReplyLabel.getText(),"Collapsed placeholder shows the native draft");
        same(0f,emojiButton.alpha,"Actual native composer hides its emoji while collapsed");
        same(0f,getCollapsedTextTranslationX(-10),"Collapsed reply text alignment");
        same(List.of(new Rect(8,560,184,616,28,255)),c.rectangles,"One full-width reply pill before the action rail");
        same(null,c.clip,"No clipped reply gap");
        same(false,c.nativeDraws.contains(chatActivityEnterView),"Do not draw the native composer over the placeholder");
        same(false,dispatchTouchEvent(new MotionEvent()),"Hidden editor must hand touches to the replacement pill");
        same(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS,chatActivityEnterView.accessibility,"No duplicate TalkBack target");

        materialReplyAttach.tap();
        same(1,attachOpens,"Collapsed attachment opens the existing native attachment menu");
        same(false,chatActivityEnterView.keyboardRequested,"Attachment never opens the keyboard");
        materialReplyView.tap();
        same(true,chatActivityEnterView.edit.focused,"Tap focuses the actual editor");
        same(true,chatActivityEnterView.keyboardRequested,"Tap opens the existing native keyboard");
        render();
        same(false,materialReplyView.clickable,"Waiting for keyboard removes redundant taps");
        materialReplyAttach.tap();
        same(1,attachOpens,"Waiting for keyboard cannot open the stale attachment");

        chatActivityEnterView.waiting=false;
        setKeyboard(.5f);
        c=render();
        same(List.of(new Rect(8,489,248,542,26.5f,255)),c.rectangles,"The same capsule interpolates between the action rail and the editor");
        same(List.of(),c.circles,"No detached decorative hole during keyboard transition");
        near(.5f,emojiButton.alpha,"Actual native emoji fades into the expanded composer");
        near((.5f-.15f)/(.65f-.15f),chatActivityEnterView.alpha,"Native editor fades in rather than jumping");
        same(true,c.nativeDraws.contains(chatActivityEnterView),"Native editor draws inside the morph");
        same(true,dispatchTouchEvent(new MotionEvent()),"Native editor owns touches as keyboard opens");
        same(false,materialReplyAttach.clickable,"Native controls replace collapsed attach");
        same(View.VISIBLE,reactionsContainerLayout.visibility,"Reaction strip fades together with reserved space");

        setKeyboard(1);
        c=render();
        same(List.of(new Rect(8,418,312,468,25,255)),c.rectangles,"Expanded reply covers native input surface at the same insets");
        near(1,emojiButton.alpha,"Expanded native emoji remains visible");
        near(1,chatActivityEnterView.alpha,"Expanded composer remains visible");
        same(View.INVISIBLE,materialReplyView.visibility,"Fully expanded hides placeholder");
        same(View.VISIBLE,reactionsContainerLayout.visibility,"Reaction strip is visible above the expanded reply");
        near(406f,reactionsContainerLayout.getY()+reactionsContainerLayout.height,"Strip is twelve dp above the composer");
        same(338,materialStoryHeight,"Card stops below its top and above strip without collision");
        setKeyboard(.4f);
        render();
        same(0,reactionsContainerLayout.resets,"Partial dismissal retains the reaction items");
        setKeyboard(0);
        chatActivityEnterView.draft=null;
        c=render();
        same(1,reactionsContainerLayout.resets,"Fully closed clears reaction strip state");
        same("Reply…",materialReplyLabel.getText(),"Reopened collapsed placeholder clears stale draft");
        same(List.of(new Rect(8,560,184,616,28,255)),c.rectangles,"Closing restores the exact collapsed pill");
        same(true,materialReplyAttach.clickable,"Closing restores the collapsed attachment target");
        starsPriceBlocked=5;
        chatActivityEnterView.overrideHint="Message for 5 ★";
        c=render();
        same("Message for 5 ★",materialReplyLabel.getText(),"Paid hint survives in the same compact reply pill");
        same(TextUtils.TruncateAt.MIDDLE,materialReplyLabel.ellipsize,"Paid amount remains at the end on a narrow phone");
        same(null,c.clip,"Paid story never draws the clipped native fallback");
        same(false,c.nativeDraws.contains(chatActivityEnterView),"No duplicate chat composer in paid story");
        same(true,materialReplyAttach.clickable,"Paid story still has the same existing attachment target");
        setKeyboard(.5f); render();
        same(0f,getCollapsedTextTranslationX(-10),"Native text stays aligned while opening paid composer");
        setKeyboard(0); render();
        starsPriceBlocked=0;
        stealthModeIsActive=true;
        chatActivityEnterView.overrideHint="Stealth mode";
        chatActivityEnterView.overrideHint2="02:15";
        c=render();
        same("Stealth mode 02:15",materialReplyLabel.getText(),"Stealth countdown remains visible");
        chatActivityEnterView.overrideHint2="02:14";
        render();
        same("Stealth mode 02:14",materialReplyLabel.getText(),"Stealth timer refreshes without switching layouts");
        same(null,c.clip,"Stealth shares the same aligned reply capsule");
    }
    void checkActionEdges() {
        for (int direction : new int[]{0, View.LAYOUT_DIRECTION_RTL}) {
            bottomActionsLinearLayout.layoutDirection=direction;
            likeButtonContainer.visibility=View.VISIBLE;
            applyMaterialStoryGeometry(true,true);
            same(direction==0?0:8,shareButton.lp.leftMargin,"Start edge of share pill");
            same(direction==0?8:0,shareButton.lp.rightMargin,"Gap stays between buttons");
            same(128,materialActionsWidth(),"Entire action rail with composer gap");
            same(null,bottomActionsLinearLayout.getLayoutTransition(),"Material action rail cannot animate stale share over like");
            same(56,shareButton.lp.width,"Equal share and like touch sizes");
            same(56,likeButtonContainer.lp.width,"Equal share and like touch sizes");
            likeButtonContainer.visibility=View.GONE;
            applyMaterialStoryGeometry(true,true);
            same(0,shareButton.lp.leftMargin,"Standalone share has no internal gap");
            same(0,shareButton.lp.rightMargin,"Standalone share reaches card edge");
            same(64,materialActionsWidth(),"Standalone action with composer gap");
        }
        applyMaterialStoryGeometry(false,false);
        same(0,shareButton.lp.leftMargin,"Classic restored left margin");
        same(0,shareButton.lp.rightMargin,"Classic restored right margin");
        same(40,shareButton.lp.width,"Classic restored size");
        same(bottomActionsTransition,bottomActionsLinearLayout.getLayoutTransition(),"Classic transition restored");
    }
    public static void main(String[] args) {
        StoryPlateHarness t=new StoryPlateHarness();
        switch (args[0]) {
            case "fade" -> t.checkActionFade();
            case "reuse" -> t.checkReusedComposer();
            case "reply" -> t.checkCollapsedComposer();
            case "edges" -> t.checkActionEdges();
        }
    }
}
class DrawHost {
    protected boolean drawChild(StoryPlateHarness.Canvas c,StoryPlateHarness.View v,long time) {
        c.nativeDraws.add(v);
        return true;
    }
    protected void dispatchDraw(StoryPlateHarness.Canvas c) {
        StoryPlateHarness view=(StoryPlateHarness)this;
        drawChild(c,view.bottomActionsLinearLayout,0);
        if (view.chatActivityEnterView != null && view.chatActivityEnterView.visibility==StoryPlateHarness.View.VISIBLE) {
            drawChild(c,view.chatActivityEnterView,0);
        }
    }
    public boolean dispatchTouchEvent(StoryPlateHarness.MotionEvent ev) { return true; }
    protected float getCollapsedTextTranslationX(float leftPadding) { return -leftPadding - 40; }
}
""".replace("NATIVE_HINT_ACCESSOR",hint_accessor).replace("METHODS", methods).replace("OFFSETS", offsets).replace("DRAW", draw)
    tmp = tmp_path_factory.mktemp("story_plates")
    path = tmp / "StoryPlateHarness.java"
    path.write_text(program)
    subprocess.run(["javac", "-d", str(tmp), str(path)], check=True)
    return tmp


@pytest.mark.parametrize("scenario", ["fade", "reuse", "reply", "edges"])
def test_material_story_reply_plates(harness, scenario):
    subprocess.run(["java", "-cp", str(harness), "StoryPlateHarness", scenario], check=True)
