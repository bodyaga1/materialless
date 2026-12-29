import java.util.*;
import java.util.function.Consumer;

/** Production onboarding adaptive layout/recreation/scroll methods with
 * deterministic synthetic Android geometry. No real device/settings. */
public class OnboardingScrollContinuityFixture {
    static final int WELCOME=0,APPEARANCE=1,MIGRATE=2,READY=3;
    static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
    static void equal(Object actual,Object expected,String label){if(!Objects.equals(actual,expected))throw new AssertionError(label+": actual="+actual+" expected="+expected);}
    static Wizard wizard(int page,int width,int height){Ui.clear();Wizard w=new Wizard();w.page=page;w.width=width;w.height=height;w.recreate();w.settle();return w;}
    static void anchored(Wizard w,View anchor,int partial){int top=w.scroll.contentTop(anchor);w.scroll.scrollTo(0,top+partial);equal(w.scroll.getScrollY(),top+partial,"fixture scroll is not at bottom clamp");}
    static int relative(Wizard w,View anchor){return w.scroll.contentTop(anchor)-w.scroll.getScrollY();}
    static void recreation(boolean view){
        Wizard w=wizard(APPEARANCE,320,640);Ui.accessibilityManager.touchExploration=true;anchored(w,w.row(5),11);int before=w.scroll.getScrollY();
        if(view)w.recreate();else w.renderAgain();
        w.settle();equal(w.scroll.getScrollY(),before,"same-page "+(view?"full view recreation":"body rebuild")+" preserves measured scroll");
    }
    static void adapt(String kind){
        boolean pin=!kind.endsWith("unpin"),preview=kind.startsWith("preview"),welcome=kind.startsWith("welcome");
        int page=preview?APPEARANCE:welcome?WELCOME:MIGRATE;
        Wizard w=wizard(page,pin?320:420,pin?640:(preview?900:750));
        Ui.accessibilityManager.touchExploration=true; // passive pin/unpin still never synthesizes accessibility focus
        boolean wasPinned=w.footer.getParent()==w.screen;equal(wasPinned,!pin,"fixture starts expected footer topology");
        if(preview)equal(w.previewPinned,!pin,"fixture starts expected preview topology");
        View mark=w.row(6);anchored(w,mark,13);int relative=relative(w,mark);
        w.resize(pin?420:320,pin?(preview?900:750):640);w.settle();
        equal(w.footer.getParent()==w.screen,pin,"production adaptive footer moves");
        if(preview)equal(w.previewPinned,pin,"production adaptive preview moves");
        equal(relative(w,mark),relative,"same visible content anchor after "+kind);
    }
    static void inlineArtOrder(){
        Wizard w=wizard(WELCOME,320,640);
        require(w.footer.getParent()==w.scrollContent&&w.scrollContent.indexOfChild(w.welcomeArt)<w.scrollContent.indexOfChild(w.footer),"normal inline welcome shows brand art before actions");
        View mark=w.row(6);anchored(w,mark,13);int prior=relative(w,mark);
        w.resize(320,479);w.settle();
        require(w.scrollContent.indexOfChild(w.footer)<w.scrollContent.indexOfChild(w.welcomeArt),"short screen puts actions before decorative art");
        equal(relative(w,mark),prior,"reordering action and art rows preserves visible art anchor");
        w.resize(320,640);w.settle();
        require(w.scrollContent.indexOfChild(w.welcomeArt)<w.scrollContent.indexOfChild(w.footer),"return to normal size restores art-first order");
        equal(relative(w,mark),prior,"restoring art-first order preserves visible art anchor");
    }
    static void inlineArtworkSize(){
        Wizard w=wizard(APPEARANCE,320,779);
        require(!w.previewPinned,"fixture preview remains inline at both sizes");
        View mark=w.row(6);anchored(w,mark,13);int prior=relative(w,mark),compact=w.personalization.preview.height;
        w.resize(320,800);w.settle();
        require(!w.previewPinned&&w.personalization.preview.height>compact,"tall narrow window expands the inline preview without pinning");
        equal(relative(w,mark),prior,"artwork growth alone preserves reading anchor");
        w.screen.resources.configuration.fontScale=1.3f;w.adaptNow();w.settle();
        equal(w.personalization.preview.height,compact,"larger type returns inline artwork to compact so controls retain room");
        equal(relative(w,mark),prior,"artwork shrink alone preserves reading anchor");
    }
    static void navigation(){
        Wizard w=wizard(MIGRATE,320,640);anchored(w,w.row(6),12);
        w.page=READY;w.renderAgain();w.settle();equal(w.scroll.getScrollY(),0,"actual new page intentionally starts at top");
    }
    static void first(){
        Wizard w=wizard(WELCOME,420,820);equal(w.scroll.getScrollY(),0,"initial welcome starts at top");require(w.footer.getParent()==w.screen,"normal measured footer pin");
    }
    static void bottom(){
        Wizard w=wizard(APPEARANCE,320,640);w.scroll.scrollTo(0,Integer.MAX_VALUE);w.resize(420,930);w.settle();
        require(w.scroll.getScrollY()>=0&&w.scroll.getScrollY()<=w.scroll.maxScroll(),"scroll never exceeds measured content range");
    }
    static void recreationTopology(String reason){
        boolean startPinned=reason.endsWith("unpin")||reason.equals("pinned-render");
        Wizard w=wizard(APPEARANCE,startPinned?420:320,startPinned?900:640);
        View mark=w.row(6);anchored(w,mark,13);int relative=relative(w,mark);
        if(reason.equals("pinned-render"))w.renderAgain();
        else{w.width=startPinned?320:420;w.height=startPinned?640:900;w.recreate();}
        w.settle();equal(relative(w,w.row(6)),relative,"logical stable anchor across rebuilt "+reason+" topology");
    }
    static void topTopology(){
        Wizard w=wizard(APPEARANCE,320,640);equal(w.scroll.getScrollY(),0,"start page top");
        w.width=420;w.height=900;w.recreate();w.settle();equal(w.scroll.getScrollY(),0,"zero offset always preserves top across pinning");
        w.resize(320,640);w.settle();equal(w.scroll.getScrollY(),0,"zero offset always preserves top on unpin");
    }
    static void neverMeasured(){
        Wizard w=wizard(MIGRATE,320,640);anchored(w,w.row(8),12);w.recreate();Ui.drain();
        require(w.pendingReadingPosition!=null&&w.readingRestoreListener!=null,"fixture pending measured restoration");
        for(int i=0;i<13;i++)w.screen.observer.dispatch();
        require(w.pendingReadingPosition==null&&w.readingRestoreListener==null,"unmeasured observer retires at bounded preDraw limit");
        w.settle();equal(w.scroll.getScrollY(),0,"expired unmeasured restore cannot jump later");
    }
    static void jump(boolean stale){
        Wizard w=wizard(MIGRATE,320,640);anchored(w,w.row(5),11);int before=w.scroll.getScrollY();TextView old=w.jumpToActions;
        w.recreate();Ui.drain();w.layoutGeometry();
        if(stale){old.performClick();w.settle();equal(w.scroll.getScrollY(),before,"retired jump button cannot cancel new owner's pending reading restore");}
        else {w.jumpToActions.performClick();w.settle();int top=w.scroll.contentTop(w.primary);require(top+w.primary.getHeight()>w.scroll.getScrollY()&&top<w.scroll.getScrollY()+w.scroll.getHeight(),"actual jump-to-actions click reveals current footer rather than restoring old offset");}
    }
    static void jumpNormal(String reason){
        boolean exploration=reason.startsWith("talkback"),touch=exploration||reason.startsWith("touch"),fallback=reason.endsWith("skip");
        Wizard w=wizard(MIGRATE,320,640);
        require(w.jumpToActions.isShown(),"fixture current inline action shortcut is shown");
        if(fallback)w.primary.enabled=false;
        View target=fallback?w.skip:w.primary, other=fallback?w.primary:w.skip;
        Ui.accessibilityManager.touchExploration=exploration;Ui.touchMode=touch;
        w.jumpToActions.performClick();w.settle();
        equal(target.isFocused(),!touch,"normal keyboard shortcut moves input focus; explicit TalkBack uses accessibility focus only");
        require(!other.isFocused(),"shortcut does not focus an unavailable or unintended action");
        int targetTop=w.scroll.contentTop(target);
        require(targetTop>=w.scroll.getScrollY()&&targetTop+target.getHeight()<=w.scroll.getScrollY()+w.scroll.getHeight(),"actual chosen action fully revealed in ordinary inline viewport");
        equal(target.accessibilityFocusRequests,exploration?1:0,"explicit TalkBack shortcut transfers accessibility focus; keyboard shortcut does not");
        equal(Ui.accessibilityFocusCalls,exploration?1:0,"no duplicate or unintended accessibility focus");
        equal(w.actionCalls,0,"shortcut only reveals, never activates the chosen action");
        equal(w.page,MIGRATE,"shortcut never changes current page");
        // The genuinely presented control remains normally actionable.
        target.performClick();equal(w.actionCalls,1,"actual selected action retains its normal navigation behavior");
    }
    static void passiveAccessibilityFocus(){
        Wizard w=wizard(MIGRATE,320,640);anchored(w,w.row(6),12);int before=w.scroll.getScrollY();
        w.recreate();Ui.drain();w.layoutGeometry();require(w.pendingReadingPosition!=null,"fixture has pending passive reading restore");
        require(w.row(1).parent.requestSendAccessibilityEvent(w.row(1),new AccessibilityEvent(AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)),"native accessibility event still accepted");
        w.settle();equal(w.scroll.getScrollY(),before,"new native focus event without explicit shortcut does not erase existing passive anchor");
    }
    static void samePageMeasured(){
        Wizard w=wizard(APPEARANCE,320,640);anchored(w,w.row(5),11);int before=w.scroll.getScrollY();
        w.recreate();
        equal(w.scroll.getScrollY(),0,"new unmeasured owner has not tried stale offset");
        // Immediate posts can run before Android has measured the new owner.
        Ui.drain();
        w.settle();equal(w.scroll.getScrollY(),before,"same-page offset retained until owner measures");
    }
    static void repeatRecreate(){
        Wizard w=wizard(APPEARANCE,320,640);anchored(w,w.row(6),12);int before=w.scroll.getScrollY();
        w.recreate();w.recreate();w.settle();equal(w.scroll.getScrollY(),before,"replacement of unmeasured owner keeps original pending position, not transient zero");
    }
    static void reviewChange(){
        Wizard w=wizard(APPEARANCE,320,640);anchored(w,w.row(5),12);
        w.reviewEditPage=APPEARANCE;w.renderAgain();w.settle();
        equal(w.scroll.getScrollY(),0,"same numeric page in new review edit route resets");
    }
    static void shorterRebuild(){
        Wizard w=wizard(MIGRATE,320,640);anchored(w,w.row(13),15);int before=w.scroll.getScrollY();
        w.rowCount=5;w.renderAgain();w.settle();require(w.scroll.maxScroll()<before,"fixture shorter measured content");
        equal(w.scroll.getScrollY(),w.scroll.maxScroll(),"saved raw fallback clamps after anchor disappears in shorter rebuild");
    }
    static void staleRestore(boolean ownerChanged){
        Wizard w=wizard(MIGRATE,320,640);anchored(w,w.row(8),10);
        w.recreate();List<Runnable> stale=w.captureCallbacks();
        if(ownerChanged){w.recreate();}else{w.page=READY;w.renderAgain();}
        w.settle();w.scroll.scrollTo(0,200);int before=w.scroll.getScrollY();
        for(Runnable r:stale)r.run();w.settle();equal(w.scroll.getScrollY(),before,"retired owner/page callback cannot undo later live scroll");
    }
    static void userCancel(String action,boolean adaptive){
        Wizard w=wizard(APPEARANCE,320,640);anchored(w,w.row(6),10);
        if(adaptive){w.width=420;w.height=900;w.screen.width=420;w.screen.height=900;w.adaptNow();}
        else {w.recreate();Ui.drain();}
        w.layoutGeometry();List<Runnable> stale=w.captureCallbacks();
        switch(action){
            case "touch":w.screen.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN));break;
            case "wheel":w.screen.dispatchGenericMotionEvent(new MotionEvent(MotionEvent.ACTION_SCROLL));break;
            case "key":w.screen.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN));break;
            case "accessibility":w.scroll.performAccessibilityAction(4096,new Bundle());break;
            default:throw new AssertionError(action);
        }
        w.scroll.scrollTo(0,180);int before=w.scroll.getScrollY();for(Runnable task:stale)task.run();w.settle();
        equal(w.scroll.getScrollY(),before,"explicit user "+action+" wins over pending "+(adaptive?"adaptive anchor":"page restore"));
    }
    static void repeatedAdaptive(){
        Wizard w=wizard(APPEARANCE,320,640);View mark=w.row(6);anchored(w,mark,13);int relative=relative(w,mark);
        // Two pin decisions before the new hierarchy is laid out, leaving
        // old measurements transiently stale. Pending anchor must survive.
        w.width=420;w.height=900;w.screen.width=420;w.screen.height=900;w.adaptNow();
        w.width=320;w.height=640;w.screen.width=320;w.screen.height=640;w.adaptNow();
        w.settle();equal(relative(w,mark),relative,"coalesced pin/unpin preserves first stable geometry");
    }
    static void stableAdaptive(){
        Wizard w=wizard(MIGRATE,420,750);View mark=w.row(6);anchored(w,mark,13);int relative=relative(w,mark),calls=w.scroll.scrollCalls;
        w.resize(430,760);w.settle();equal(relative(w,mark),relative,"unchanged topology keeps visible offset");
        equal(w.scroll.scrollCalls,calls,"no unnecessary restorative scroll for unchanged topology");
    }
    static void fontScale(){
        Wizard w=wizard(APPEARANCE,420,900);View mark=w.row(6);anchored(w,mark,13);int relative=relative(w,mark);
        w.screen.resources.configuration.fontScale=1.5f;w.adaptNow();w.settle();
        require(!w.previewPinned&&w.footer.getParent()==w.scrollContent,"large text fallback unpins preview/footer");
        equal(relative(w,mark),relative,"large text adaptive fallback preserves anchor");
    }
    static void routeChange(String reason){
        Wizard w=wizard(MIGRATE,320,640);anchored(w,w.row(6),12);
        if(reason.equals("direct"))w.directMigration=true;else w.appearanceCommitAttempted=true;
        w.renderAgain();w.settle();equal(w.scroll.getScrollY(),0,"changed route/apply state is not the former reading context");
    }
    static void touchDuringAdaptive(){
        Wizard w=wizard(APPEARANCE,320,640);View anchor=w.row(6);anchored(w,anchor,11);
        w.screen.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN));
        w.width=420;w.height=900;w.screen.width=420;w.screen.height=900;w.adaptNow();
        w.layoutGeometry();w.scroll.scrollTo(0,200);int before=w.scroll.getScrollY();
        w.settle();equal(w.scroll.getScrollY(),before,"active touch prevents adaptive anchor from stealing manual scroll");
        w.screen.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_UP));
    }
    static void reveal(boolean outside){
        Wizard w=wizard(MIGRATE,320,640);anchored(w,w.row(10),12);int prior=w.scroll.getScrollY();
        w.recreate();Ui.drain();w.layoutGeometry();
        View row=w.row(outside?9:0);
        boolean moved=w.scroll.requestChildRectangleOnScreen(row,new Rect(0,0,row.getWidth(),row.getHeight()),true);
        equal(moved,outside,"native rectangle request moves only offscreen control");int after=w.scroll.getScrollY();w.settle();
        equal(w.scroll.getScrollY(),outside?after:prior,outside?"real reveal wins over old reading anchor":"no-op rectangle request preserves pending restore");
    }
    static void staleReveal(){
        Wizard w=wizard(MIGRATE,320,640);anchored(w,w.row(10),12);int prior=w.scroll.getScrollY();
        ScrollView old=w.scroll;View oldRow=w.row(1);w.recreate();Ui.drain();w.layoutGeometry();
        require(old.requestChildRectangleOnScreen(oldRow,new Rect(0,0,oldRow.getWidth(),oldRow.getHeight()),true),"old detached scroll synthetic request actually moves old owner");
        w.settle();equal(w.scroll.getScrollY(),prior,"old scroll's rectangle reveal cannot cancel current owner restore");
    }
    static void touchRerender(){
        Wizard w=wizard(APPEARANCE,320,640);anchored(w,w.row(6),12);
        w.screen.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN));
        w.renderAgain();Ui.drain();w.layoutGeometry();
        // Another scroll position is observed before the next MOVE/UP; a
        // passive restoration must not run while the same touch is active.
        w.scroll.scrollTo(0,180);w.settle();equal(w.scroll.getScrollY(),180,"same-page rerender cannot restore during ongoing touch without any MOVE");
        w.screen.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_UP));
    }
    static void focusedFooter(){
        Wizard w=wizard(MIGRATE,420,750);Ui.accessibilityManager.touchExploration=true;View button=w.footer.getChildAt(0);button.requestFocus();anchored(w,w.row(5),11);
        w.resize(320,640);w.settle();equal(w.footer.getParent(),w.scrollContent,"focused footer moved inline");
        int top=w.scroll.contentTop(button);
        require(top+button.getHeight()>w.scroll.getScrollY()&&top<w.scroll.getScrollY()+w.scroll.getHeight(),"keyboard-focused inline footer action remains visible after reparent");
    }
    static void focusFallback(boolean disabled){
        Wizard w=wizard(MIGRATE,420,750);View button=w.footer.getChildAt(0);button.requestFocus();View mark=w.row(5);anchored(w,mark,11);int relative=relative(w,mark);
        Ui.watchedRemoval=w.footer;Ui.focusFallback=w.row(1);Ui.onRemoval=()->{if(disabled)button.enabled=false;};
        w.resize(320,640);w.settle();
        if(disabled){require(!button.isFocused(),"a disabled prior focus is not forcibly restored");}
        else {require(button.isFocused(),"exact visible prior input focus reclaims auto-fallback focus after synchronous reparent");int top=w.scroll.contentTop(button);require(top+button.getHeight()>w.scroll.getScrollY()&&top<w.scroll.getScrollY()+w.scroll.getHeight(),"reclaimed inline footer focus visible");}
    }
    static void staleFocus(boolean ownerChanged){
        Wizard w=wizard(MIGRATE,420,750);View prior=w.footer.getChildAt(0),container=w.footer,owner=w.screen;int generation=w.renderedContentGeneration;
        if(ownerChanged)w.recreate();else w.renderAgain();w.settle();
        prior.focused=false;int calls=prior.focusRequests;w.testRestoreFocus(prior,container,owner,generation,false);
        equal(prior.focusRequests,calls,"obsolete render or owner never restores prior focus");
    }
    static void directAction(String reason){
        boolean stale=reason.startsWith("stale-"),skip=reason.endsWith("skip");
        Wizard w=wizard(MIGRATE,320,640);anchored(w,w.row(6),12);int before=w.scroll.getScrollY();TextView previous=skip?w.skip:w.primary;
        w.recreate();Ui.drain();w.layoutGeometry();
        if(stale){previous.performClick();w.settle();equal(w.actionCalls,0,"obsolete native action identity never invokes action");equal(w.scroll.getScrollY(),before,"obsolete action cannot cancel pending current restore");}
        else{(skip?w.skip:w.primary).performClick();w.scroll.scrollTo(0,200);w.settle();equal(w.actionCalls,1,"actual current action invoked once");equal(w.scroll.getScrollY(),200,"explicit direct action cancels passive restore even if navigation has not happened");}
    }
    static void reentrantFocus(String stage){
        Wizard w=wizard(APPEARANCE,420,900);require(w.previewPinned&&w.footer.getParent()==w.screen,"fixture pinned preview/footer");
        OnboardingPersonalization oldPersonalization=w.personalization;
        w.width=320;w.height=640;w.screen.width=320;w.screen.height=640;w.layoutGeometry();
        if(stage.equals("measure")){
            Ui.watchedMeasure=w.footer;Ui.measureHook=()->{w.page=MIGRATE;w.renderAgain();};
            ViewGroup before=w.footer.getParent();
            w.adaptNow();
            equal(w.page,MIGRATE,"reentrant measure rendered another page");
            equal(w.footer.getParent(),before,"retired adaptive decision cannot move footer after measure reentry");
        }else{
            View focus=stage.equals("preview")?oldPersonalization.preview:w.primary;
            // Footer/preview was visible and focused before the adaptive move.
            focus.requestFocus();Ui.watchedFocus=focus;
            Ui.focusHook=()->{w.page=MIGRATE;w.renderAgain();};
            w.adaptNow();equal(w.page,MIGRATE,"actual focus callback rendered another page");
            if(stage.equals("footer"))require(oldPersonalization.getPreviewPanel().getParent()==null,"retired footer pass must not move old preview after newer render");
        }
        w.settle();require(w.pendingReadingPosition==null,"obsolete adaptive pass leaves no pending anchor on newer page");
        if(stage.equals("footer")){
            require(oldPersonalization.getPreviewPanel().getParent()==null,"obsolete pass never moves detached preview");
            // Native focused footer survives the page rebuild and may be
            // revealed by ScrollView after layout. That is input focus, not
            // restoration of the obsolete reading anchor.
            if(w.primary.isFocused()){int top=w.scroll.contentTop(w.primary);require(top+w.primary.getHeight()>w.scroll.getScrollY()&&top<w.scroll.getScrollY()+w.scroll.getHeight(),"surviving current focused action remains visible");}
        }else equal(w.scroll.getScrollY(),0,"new page owns top, not prior adaptive anchor");
    }
    static void detachedOwner(){
        Wizard w=wizard(APPEARANCE,320,640);anchored(w,w.row(5),11);int before=w.scroll.getScrollY();
        // Android may detach old view before createView captures its measured geometry.
        w.screen.detach();w.recreate();w.settle();
        equal(w.scroll.getScrollY(),before,"detached measured old view retains same-page reading position");
    }
    static void paused(boolean destroy){
        Wizard w=wizard(MIGRATE,320,640);anchored(w,w.row(7),12);int prior=w.scroll.getScrollY();
        w.recreate();List<Runnable> stale=w.captureCallbacks();
        if(destroy)w.onFragmentDestroy();else w.onPause();
        w.layout();for(Runnable task:stale)task.run();w.settle();equal(w.scroll.getScrollY(),0,"paused/destroyed owner no pending scroll execution");
        if(!destroy){w.onResume();w.settle();equal(w.scroll.getScrollY(),prior,"same context resumes measured reading restore");}
    }
    static void personalizationInteraction(boolean stale){
        Wizard w=wizard(APPEARANCE,320,640);anchored(w,w.row(6),12);int prior=w.scroll.getScrollY();OnboardingPersonalization old=w.personalization;
        w.recreate();Ui.drain();w.layoutGeometry();
        if(stale){old.interact();w.settle();equal(w.scroll.getScrollY(),prior,"retired personalization callback cannot cancel fresh reading restore");}
        else {w.personalization.interact();w.scroll.scrollTo(0,180);w.settle();equal(w.scroll.getScrollY(),180,"actual choice interaction abandons passive restoration");}
    }
    public static void main(String[] args){String[] a=args[0].split(":");switch(a[0]){
        case "recreate":recreation(true);break;case "render":recreation(false);break;
        case "adapt":adapt(a[1]);break;case "inline-art-order":inlineArtOrder();break;case "inline-artwork-size":inlineArtworkSize();break;case "recreate-topology":recreationTopology(a[1]);break;case "top-topology":topTopology();break;case "measured":samePageMeasured();break;case "unmeasured":neverMeasured();break;case "jump":jump(a[1].equals("stale"));break;case "jump-normal":jumpNormal(a[1]);break;case "passive-a11y-focus":passiveAccessibilityFocus();break;case "repeat-recreate":repeatRecreate();break;
        case "review-change":reviewChange();break;case "shorter":shorterRebuild();break;case "stale-owner":staleRestore(true);break;case "stale-page":staleRestore(false);break;
        case "user-page":userCancel(a[1],false);break;case "user-adapt":userCancel(a[1],true);break;case "repeat-adapt":repeatedAdaptive();break;case "stable-adapt":stableAdaptive();break;case "font-scale":fontScale();break;case "route-change":routeChange(a[1]);break;case "touch-adapt":touchDuringAdaptive();break;case "touch-rerender":touchRerender();break;case "reveal":reveal(a[1].equals("actual"));break;case "stale-reveal":staleReveal();break;case "focused-footer":focusedFooter();break;case "detached":detachedOwner();break;case "reentrant-adapt":reentrantFocus(a[1]);break;case "focus-fallback":focusFallback(false);break;case "focus-disabled":focusFallback(true);break;case "focus-stale-generation":staleFocus(false);break;case "focus-stale-owner":staleFocus(true);break;case "direct-action":directAction(a[1]);break;case "pause-resume":paused(false);break;case "destroy-stale":paused(true);break;case "personalization-interaction":personalizationInteraction(false);break;case "stale-personalization":personalizationInteraction(true);break;case "navigate":navigation();break;case "first":first();break;case "bottom":bottom();break;
        default:throw new AssertionError(args[0]);} if(!args[0].startsWith("jump-normal:talkback"))equal(Ui.accessibilityFocusCalls,0,"passive layout, restore, or keyboard does not manufacture TalkBack focus");}
}
class Wizard extends BaseFragment {
    static final int WELCOME=0,APPEARANCE=1,MIGRATE=2,READY=3,MATCH_PARENT=-1,WRAP_CONTENT=-2;
    static final int MAX_READING_DP=100000,MAX_READING_ANCHOR=255,MAX_READING_RESTORE_WAITS=12;
    int page=WELCOME,reviewEditPage=-1,renderedPage=-1,width=320,height=640,adaptiveGeneration,rowCount=24;
    boolean previewPinned,adaptiveQueued,directMigration,appearanceCommitAttempted;
    int renderedReviewEditPage=-1,readingRestoreGeneration,renderedContentGeneration,actionCalls;boolean renderedDirectMigration,renderedAppearanceCommitAttempted,readingTouchActive;
    ReadingPosition pendingReadingPosition;ViewTreeObserver readingRestoreObserver;ViewTreeObserver.OnPreDrawListener readingRestoreListener;
    ShortcutReveal pendingShortcutReveal;ViewTreeObserver shortcutRevealObserver;ViewTreeObserver.OnPreDrawListener shortcutRevealListener;int shortcutRevealGeneration;boolean shortcutRevealExecuting;
    boolean pickerOpen,pickerAwaiting,pickerNeedsRetry,completing,fromSettings=true;OnboardingPickerOrigin pickerOrigin;Runnable importPoll=()->{};
    Runnable adaptLayout;View adaptiveOwner;
    LinearLayout screen,body,scrollContent,footer,welcomeArt,appearancePreviewSlot,header;
    ScrollView scroll;TextView jumpToActions,primary,skip,picker,importStatus,pageTitle,appearanceImport;
    OnboardingPersonalization personalization;OnboardingPersonalization.Draft draft;
    Object activeTransitionConsent;
    final List<View> rows=new ArrayList<>();
    static int dp(int d){return d;}
    void cancelPageMotion(){}
    void updateChrome(){updateJumpToActionsEnabled();}
    Object getResourceProvider(){return null;}
    void retirePicker(boolean retry){pickerOrigin=null;pickerOpen=pickerAwaiting=false;pickerNeedsRetry=retry;}
    boolean canChoosePluginsForSession(){return true;}
    void refreshImport(){}void nextPage(){actionCalls++;}void requestExit(boolean classic){actionCalls++;}
    void recreate(){
        //PRODUCTION_CREATE_PREFIX
        replaceViews();
        renderPage(false);
    }
    void renderAgain(){renderPage(false);}
    void replaceViews(){
        if(screen!=null)screen.detach();
        Context context=new Context();
        //PRODUCTION_SCREEN_CTOR
        screen.width=width;screen.height=height;
        scrollContent=new LinearLayout();header=new LinearLayout();header.addView(new View(100));jumpToActions=new TextView(40);jumpToActions.setVisibility(View.GONE);
        //PRODUCTION_JUMP_ACTION
        header.addView(jumpToActions);scrollContent.addView(header);
        //PRODUCTION_SCROLL_CTOR
        scroll.addView(scrollContent);
        body=new LinearLayout();scrollContent.addView(body);
        welcomeArt=new LinearLayout();scrollContent.addView(welcomeArt);
        footer=new LinearLayout();primary=new TextView(60);skip=new TextView(60);
        //PRODUCTION_PRIMARY_ACTION
        //PRODUCTION_SKIP_ACTION
        footer.addView(primary);footer.addView(skip);scrollContent.addView(footer);
        appearancePreviewSlot=new LinearLayout();appearancePreviewSlot.setPadding(0,4,0,4);appearancePreviewSlot.setVisibility(View.GONE);
        screen.addView(scroll,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));screen.addView(appearancePreviewSlot);
        fragmentView=screen;previewPinned=false;
    }
    void rebuildBody(){
        pageTitle=new TextView(40);body.addView(pageTitle);body.addView(new View(40));rows.clear();
        if(page==APPEARANCE){
            ensurePersonalization(body.getContext());
            personalization.placePreview(false);View choices=personalization.getView();if(choices.getParent()!=null)((ViewGroup)choices.getParent()).removeView(choices);
            body.addView(choices);
            rows.addAll(personalization.rows);
        }else{
            ViewGroup lane=page==WELCOME?welcomeArt:body;
            for(int i=0;i<rowCount;i++){View row=new View(60);rows.add(row);lane.addView(row);}
        }
    }
    View row(int i){return rows.get(i);}
    void resize(int w,int h){width=w;height=h;screen.width=w;screen.height=h;layout();queueAdaptiveLayout();}
    void layoutGeometry(){screen.layoutScreen(width,height);}
    void layout(){layoutGeometry();screen.dispatchPreDrawTree();}
    void adaptNow(){adaptToWindow();}
    void testRestoreFocus(View focus,View container,View owner,int generation,boolean pinned){restoreMovedInputFocus(focus,container,owner,generation,pinned);}
    List<Runnable> captureCallbacks(){ArrayList<Runnable> out=new ArrayList<>();for(Ui.Event e:Ui.q)out.add(e.task);screen.captureListeners(out);return out;}
    void settle(){for(int i=0;i<12;i++){layout();Ui.drain();layout();if(Ui.empty())break;}layout();}
    //PRODUCTION_RENDER
    //PRODUCTION_ADAPTIVE
}
class BaseFragment {View fragmentView;Activity activity=new Activity();boolean isPaused,isFinished;Activity getParentActivity(){return activity;}boolean isLastFragment(){return true;}boolean isRemovingFromStack(){return false;}static boolean hasSheets(BaseFragment owner){return false;}Dialog getVisibleDialog(){return null;}public void onPause(){isPaused=true;}public void onResume(){isPaused=false;}public void onFragmentDestroy(){isFinished=true;}}
class OnboardingPickerOrigin{interface Host{boolean allowsOnboardingPickerResult(BaseFragment owner);}Object currentActivity(){return null;}}
class Activity implements OnboardingPickerOrigin.Host{boolean isFinishing(){return false;}boolean isDestroyed(){return false;}public boolean allowsOnboardingPickerResult(BaseFragment owner){return owner.activity==this;}}
class Dialog{boolean isShowing(){return false;}}
class Context{static final String ACCESSIBILITY_SERVICE="accessibility";Object getSystemService(String service){return ACCESSIBILITY_SERVICE.equals(service)?Ui.accessibilityManager:null;}}
class AccessibilityManager{boolean touchExploration;boolean isTouchExplorationEnabled(){return touchExploration;}boolean isEnabled(){return touchExploration;}}
class Resources {final Configuration configuration=new Configuration();final DisplayMetrics metrics=new DisplayMetrics();Configuration getConfiguration(){return configuration;}DisplayMetrics getDisplayMetrics(){return metrics;}}
class DisplayMetrics{float density=1f;}
class Configuration {float fontScale=1f;}
class Rect {int left,top,right,bottom;Rect(){}Rect(Rect other){set(other);}Rect(int l,int t,int r,int b){set(l,t,r,b);}void set(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;}void set(Rect other){set(other.left,other.top,other.right,other.bottom);}int height(){return bottom-top;}int width(){return right-left;}boolean isEmpty(){return right<=left||bottom<=top;}boolean intersect(int l,int t,int r,int b){int nl=Math.max(left,l),nt=Math.max(top,t),nr=Math.min(right,r),nb=Math.min(bottom,b);if(nl>=nr||nt>=nb)return false;set(nl,nt,nr,nb);return true;}void offset(int x,int y){left+=x;right+=x;top+=y;bottom+=y;}}
class Ui {
    static class Event{final View owner;final Runnable task;Event(View v,Runnable r){owner=v;task=r;}}
    static final ArrayList<Event> q=new ArrayList<>();static final AccessibilityManager accessibilityManager=new AccessibilityManager();static int accessibilityFocusCalls;static boolean touchMode;static View watchedRemoval,focusFallback,watchedFocus,watchedMeasure;static Runnable onRemoval,focusHook,measureHook;
    static void clear(){q.clear();accessibilityManager.touchExploration=false;accessibilityFocusCalls=0;touchMode=false;watchedRemoval=focusFallback=watchedFocus=watchedMeasure=null;onRemoval=focusHook=measureHook=null;}
    static boolean empty(){return q.isEmpty();}
    static void drain(){int guard=0;while(!q.isEmpty()){if(++guard>100)throw new AssertionError("event queue loop");Event e=q.remove(0);e.task.run();}}
}
class ViewTreeObserver {
    interface OnPreDrawListener {boolean onPreDraw();}
    final List<OnPreDrawListener> listeners=new ArrayList<>();boolean alive=true;
    boolean isAlive(){return alive;}void addOnPreDrawListener(OnPreDrawListener l){listeners.add(l);}
    void removeOnPreDrawListener(OnPreDrawListener l){listeners.remove(l);}
    void dispatch(){for(OnPreDrawListener listener:new ArrayList<>(listeners))listener.onPreDraw();}
}
class MotionEvent {
    static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3,ACTION_SCROLL=8;
    final int action;MotionEvent(int action){this.action=action;}int getActionMasked(){return action;}int getAction(){return action;}
}
class AccessibilityEvent{static final int TYPE_VIEW_ACCESSIBILITY_FOCUSED=32768;final int eventType;AccessibilityEvent(int type){eventType=type;}int getEventType(){return eventType;}}
class AccessibilityNodeInfo{static final int ACTION_SCROLL_FORWARD=4096,ACTION_SCROLL_BACKWARD=8192,ACTION_SCROLL_UP=16908344,ACTION_SCROLL_DOWN=16908346,ACTION_ACCESSIBILITY_FOCUS=64;static class AccessibilityAction{static final AccessibilityAction ACTION_SCROLL_UP=new AccessibilityAction(16908344),ACTION_SCROLL_DOWN=new AccessibilityAction(16908346),ACTION_SHOW_ON_SCREEN=new AccessibilityAction(16908342);final int id;AccessibilityAction(int id){this.id=id;}int getId(){return id;}}}
class KeyEvent {
    static final int ACTION_DOWN=0,ACTION_UP=1,KEYCODE_DPAD_UP=19,KEYCODE_DPAD_DOWN=20,KEYCODE_DPAD_LEFT=21,KEYCODE_DPAD_RIGHT=22,KEYCODE_DPAD_CENTER=23,KEYCODE_PAGE_UP=92,KEYCODE_PAGE_DOWN=93,KEYCODE_SPACE=62,KEYCODE_TAB=61,KEYCODE_ENTER=66,KEYCODE_MOVE_HOME=122,KEYCODE_MOVE_END=123;
    final int action,key;KeyEvent(int a,int k){action=a;key=k;}int getAction(){return action;}int getKeyCode(){return key;}
}
class Bundle{
    final Map<String,Object> values=new HashMap<>();
    void putInt(String k,int v){values.put(k,v);}void putBoolean(String k,boolean v){values.put(k,v);}void putBundle(String k,Bundle v){values.put(k,v);}
    int getInt(String k){return getInt(k,0);}int getInt(String k,int d){Object v=values.get(k);return v instanceof Integer?(Integer)v:d;}
    boolean getBoolean(String k){return getBoolean(k,false);}boolean getBoolean(String k,boolean d){Object v=values.get(k);return v instanceof Boolean?(Boolean)v:d;}
    Bundle getBundle(String k){Object v=values.get(k);return v instanceof Bundle?(Bundle)v:null;}boolean containsKey(String k){return values.containsKey(k);}Object get(String k){return values.get(k);}
}
class AndroidUtilities{static float density=1f;static int dp(float px){return Math.round(px);}static void cancelRunOnUIThread(Runnable r){} }
class View {
    static final int VISIBLE=0,GONE=8;int visibility=VISIBLE,natural,layoutHeight=-2,width,height,top,padTop,padBottom,padLeft,padRight,measuredHeight;
    boolean attached=true,layoutRequested=true,focused,enabled=true,focusable=true;float alpha=1f;int focusRequests,accessibilityFocusRequests;ViewGroup parent;OnClickListener click;final ViewTreeObserver observer=new ViewTreeObserver();final Context context=new Context();final Resources resources=new Resources();String pane="";
    View(){this(0);}View(int natural){this.natural=natural;}
    static class MeasureSpec{static final int EXACTLY=1,UNSPECIFIED=0;static int makeMeasureSpec(int size,int mode){return size;}static int getSize(int spec){return spec;}}
    Context getContext(){return context;}Resources getResources(){return resources;}
    ViewGroup getParent(){return parent;}View getRootView(){View v=this;while(v.parent!=null)v=v.parent;return v;}ViewTreeObserver getViewTreeObserver(){return observer;}int getTop(){return top;}int getBottom(){return top+height;}int getLeft(){return 0;}int getRight(){return width;}float getY(){return top;}float getTranslationY(){return 0f;}float getAlpha(){return alpha;}void setAlpha(float value){alpha=value;}int getHeight(){return height;}int getWidth(){return width;}int getMeasuredHeight(){return measuredHeight;}
    int getPaddingTop(){return padTop;}int getPaddingBottom(){return padBottom;}int getPaddingLeft(){return padLeft;}int getPaddingRight(){return padRight;}
    void setPadding(int l,int t,int r,int b){padLeft=l;padTop=t;padRight=r;padBottom=b;requestLayout();}
    interface OnClickListener{void onClick(View v);}void setOnClickListener(OnClickListener c){click=c;}void performClick(){if(click!=null)click.onClick(this);}boolean isEnabled(){return enabled;}void setEnabled(boolean value){enabled=value;}boolean isFocusable(){return focusable;}boolean isInTouchMode(){return Ui.touchMode;}void setFocusable(boolean b){focusable=b;}
    void setVisibility(int value){if(visibility!=value){visibility=value;requestLayout();}}int getVisibility(){return visibility;}
    boolean isAttachedToWindow(){return attached;}boolean isLaidOut(){return width>0&&height>=0&&!layoutRequested;}boolean isLayoutRequested(){return layoutRequested;}
    boolean isShown(){return visibility==VISIBLE&&attached&&(parent==null||parent.isShown());}
    void requestLayout(){layoutRequested=true;if(parent!=null)parent.requestLayout();}
    boolean post(Runnable task){Ui.q.add(new Ui.Event(this,task));return true;}void postOnAnimation(Runnable task){post(task);}
    boolean removeCallbacks(Runnable task){return Ui.q.removeIf(e->e.owner==this&&e.task==task);}
    void detach(){attached=false;observer.alive=false;}
    void dispatchPreDrawTree(){observer.dispatch();}
    void captureListeners(List<Runnable> out){for(ViewTreeObserver.OnPreDrawListener listener:observer.listeners)out.add(()->listener.onPreDraw());}
    ViewGroup.LayoutParams layoutParams;
    ViewGroup.LayoutParams getLayoutParams(){return layoutParams;}
    void setLayoutParams(ViewGroup.LayoutParams lp){layoutParams=lp;layoutHeight=lp.height;requestLayout();}
    int naturalHeight(){return visibility==GONE?0:Math.max(0,layoutHeight>=0?layoutHeight:natural+padTop+padBottom);}
    protected void onMeasure(int w,int h){width=w;measuredHeight=naturalHeight();}void measure(int w,int h){onMeasure(w,h);if(this==Ui.watchedMeasure&&Ui.measureHook!=null){Runnable hook=Ui.measureHook;Ui.watchedMeasure=null;Ui.measureHook=null;hook.run();}}
    void layoutNatural(int w,int y){width=w;top=y;height=naturalHeight();layoutRequested=false;}
    View findFocus(){return focused?this:null;}void clearFocusTree(){focused=false;}boolean isFocused(){return focused;}boolean hasFocus(){return findFocus()!=null;}boolean requestFocus(){focusRequests++;if(!enabled||!focusable)return false;getRootView().clearFocusTree();focused=true;for(ViewGroup par=parent;par!=null;par=par.parent)if(par instanceof ScrollView s){if(s.isLayoutRequested())s.pendingFocus=this;else s.revealFocus(this);break;}if(this==Ui.watchedFocus&&Ui.focusHook!=null){Runnable hook=Ui.focusHook;Ui.watchedFocus=null;Ui.focusHook=null;hook.run();}return true;}
    boolean requestRectangleOnScreen(Rect rect,boolean immediate){
        for(ViewGroup par=parent;par!=null;par=par.parent)if(par instanceof ScrollView s)return s.requestChildRectangleOnScreen(this,rect,immediate);
        return false;
    }
    String getAccessibilityPaneTitle(){return pane;}void setAccessibilityPaneTitle(CharSequence s){pane=s.toString();}
    void getDrawingRect(Rect out){out.set(0,0,width,height);}
    boolean getGlobalVisibleRect(Rect r){if(!isShown())return false;int[] xy=new int[2];getLocationOnScreen(xy);r.set(xy[0],xy[1],xy[0]+width,xy[1]+height);for(View p=parent;p!=null;p=p.parent){if(p instanceof ScrollView||p.parent==null){int[] parentXY=new int[2];p.getLocationOnScreen(parentXY);if(!r.intersect(parentXY[0],parentXY[1],parentXY[0]+p.width,parentXY[1]+p.height))return false;}}return !r.isEmpty();}
    boolean getLocalVisibleRect(Rect r){if(!getGlobalVisibleRect(r))return false;int[] xy=new int[2];getLocationOnScreen(xy);r.offset(-xy[0],-xy[1]);return true;}
    void getLocationOnScreen(int[] xy){int y=0;for(View v=this;v!=null;v=v.parent){y+=v.top;if(v.parent instanceof ScrollView)y-=((ScrollView)v.parent).scrollY;}xy[0]=0;xy[1]=y;}
    boolean dispatchTouchEvent(MotionEvent event){return true;}boolean onTouchEvent(MotionEvent event){return true;}
    boolean dispatchGenericMotionEvent(MotionEvent event){return true;}boolean onGenericMotionEvent(MotionEvent event){return true;}
    boolean dispatchKeyEvent(KeyEvent event){return true;}boolean performAccessibilityAction(int action,Bundle args){if(action==AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS){accessibilityFocusRequests++;Ui.accessibilityFocusCalls++;if(parent!=null)parent.requestSendAccessibilityEvent(this,new AccessibilityEvent(AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED));}return true;}
    void invalidate(){}void postInvalidateOnAnimation(){invalidate();}
    void requestLayoutIfNeeded(){requestLayout();}

}
class ViewGroup extends View{
    final List<View> children=new ArrayList<>();
    static class LayoutParams{int width,height;LayoutParams(int w,int h){width=w;height=h;}}
    ViewGroup(){super();}
    public boolean onRequestSendAccessibilityEvent(View child,AccessibilityEvent event){return true;}
    boolean requestSendAccessibilityEvent(View child,AccessibilityEvent event){return onRequestSendAccessibilityEvent(child,event)&&(parent==null||parent.requestSendAccessibilityEvent(this,event));}
    void addView(View child){addView(child,children.size(),new LayoutParams(-1,-2));}
    void addView(View child,LayoutParams params){addView(child,children.size(),params);}
    void addView(View child,int index,LayoutParams params){if(child.parent!=null)throw new AssertionError("already parented");children.add(Math.max(0,index),child);child.parent=this;child.attached=attached;child.observer.alive=attached;child.setLayoutParams(params);requestLayout();}
    void removeView(View child){if(children.remove(child)){
        boolean hadFocus=child.findFocus()!=null;child.parent=null;child.attached=false;
        if(child==Ui.watchedRemoval){if(hadFocus)child.clearFocusTree();if(Ui.focusFallback!=null)Ui.focusFallback.requestFocus();if(Ui.onRemoval!=null)Ui.onRemoval.run();Ui.watchedRemoval=null;}
        requestLayout();
    }}
    void removeAllViews(){for(View child:new ArrayList<>(children))removeView(child);}
    int indexOfChild(View child){return children.indexOf(child);}int getChildCount(){return children.size();}View getChildAt(int i){return children.get(i);}
    @Override void detach(){super.detach();for(View child:children)child.detach();}
    @Override void dispatchPreDrawTree(){super.dispatchPreDrawTree();for(View child:new ArrayList<>(children))if(child.attached)child.dispatchPreDrawTree();}
    @Override void captureListeners(List<Runnable> out){super.captureListeners(out);for(View child:children)child.captureListeners(out);}
    @Override int naturalHeight(){if(visibility==GONE)return 0;int total=padTop+padBottom;for(View child:children)total+=child.naturalHeight();return layoutHeight>=0?layoutHeight:total;}
    @Override void layoutNatural(int w,int y){super.layoutNatural(w,y);int next=padTop;for(View child:children){child.attached=attached;child.observer.alive=attached;child.layoutNatural(w,next);next+=child.height;}}
    @Override void clearFocusTree(){super.clearFocusTree();for(View child:children)child.clearFocusTree();}
    @Override View findFocus(){View f=super.findFocus();if(f!=null)return f;for(View child:children){f=child.findFocus();if(f!=null)return f;}return null;}
    void offsetDescendantRectToMyCoords(View descendant,Rect rect){for(View child=descendant;child!=this;child=child.parent){if(child==null)throw new AssertionError("not descendant");rect.offset(0,child.top);}}
}
class LinearLayout extends ViewGroup{LinearLayout(){}LinearLayout(Context context){}
    static class LayoutParams extends ViewGroup.LayoutParams{
        int leftMargin,rightMargin,topMargin,bottomMargin;
        LayoutParams(int w,int h){super(w,h);}LayoutParams(int w,int h,float weight){super(w,h);}
    }
    void layoutScreen(int w,int h){width=w;height=h;layoutRequested=false;int pinned=padTop+padBottom;for(View child:children)if(!(child instanceof ScrollView))pinned+=child.naturalHeight();
        int y=padTop;for(View child:children){child.attached=attached;if(child instanceof ScrollView)((ScrollView)child).layoutViewport(w,y,Math.max(0,h-pinned));else child.layoutNatural(w,y);y+=child.height;}}
}
class ScrollView extends ViewGroup{
    static class LayoutParams extends ViewGroup.LayoutParams{LayoutParams(int w,int h){super(w,h);}}
    int scrollY,scrollCalls;View pendingFocus;ScrollView(){}ScrollView(Context context){}
    void layoutViewport(int w,int y,int h){width=w;top=y;height=h;layoutRequested=false;for(View child:children)child.layoutNatural(w,0);scrollY=Math.min(scrollY,maxScroll());if(pendingFocus!=null){View f=pendingFocus;pendingFocus=null;revealFocus(f);}}
    int maxScroll(){return children.isEmpty()?0:Math.max(0,children.get(0).height-height);}
    void revealFocus(View child){
        // Native ScrollView requestChildFocus/onLayout uses internal scrollToChild,
        // not the public requestChildRectangleOnScreen callback.
        View v=child;while(v!=null&&v!=this)v=v.parent;if(v!=this)return;
        int y=contentTop(child);if(y<scrollY)scrollTo(0,y);else if(y+child.height>scrollY+height)scrollTo(0,y+child.height-height);
    }
    boolean requestChildRectangleOnScreen(View child,Rect rectangle,boolean immediate){
        int y=contentTop(child)+rectangle.top,old=scrollY;
        if(y<scrollY)scrollTo(0,y);else if(y+rectangle.height()>scrollY+height)scrollTo(0,y+rectangle.height()-height);
        return old!=scrollY;
    }
    int getScrollY(){return scrollY;}int getScrollX(){return 0;}
    void scrollTo(int x,int y){scrollCalls++;int old=scrollY;scrollY=Math.max(0,Math.min(y,maxScroll()));if(old!=scrollY)onScrollChanged(x,scrollY,0,old);}
    void smoothScrollTo(int x,int y){scrollTo(x,y);}boolean canScrollVertically(int direction){return direction<0?scrollY>0:scrollY<maxScroll();}
    protected void onScrollChanged(int x,int y,int oldX,int oldY){}
    int contentTop(View target){Rect r=new Rect();target.getDrawingRect(r);offsetDescendantRectToMyCoords(target,r);return r.top;}
}
class TextView extends View{TextView(int h){super(h);}CharSequence getText(){return "page";}}
class Build{static class VERSION{static final int SDK_INT=28;}}
class TextUtils{static boolean equals(CharSequence a,CharSequence b){return Objects.equals(a,b);}}
class OnboardingPersonalization{
    static class Draft{}
    final LinearLayout root=new LinearLayout(),previewPanel=new LinearLayout(),advancedOptions=new LinearLayout(),appearanceOptions=new LinearLayout(),shapeOptions=new LinearLayout();final View preview=new View();final TextView previewLabel=new TextView(24),quickPreviewLink=new TextView(40),advancedPreviewLink=new TextView(40);final List<View> rows=new ArrayList<>(),readingAnchors;Runnable readingInteractionCallback,onDraftChanged;Consumer<View> previewReturnCallback;
    OnboardingPersonalization(Context context,Object provider,Draft draft,Object host){this(context,provider,draft);}
    OnboardingPersonalization(Context context,Object provider,Draft draft){
        previewPanel.addView(preview,new LinearLayout.LayoutParams(-1,PREVIEW_COMPACT_DP));
        previewPanel.addView(previewLabel,new LinearLayout.LayoutParams(-1,-2));root.addView(previewPanel);
        for(int i=0;i<24;i++){if(i==8)root.addView(advancedOptions);if(i==12)advancedOptions.addView(appearanceOptions);
            LinearLayout lane=i<8?root:i<12?advancedOptions:appearanceOptions;View row=new View(60);rows.add(row);lane.addView(row);
            if(i==2)root.addView(quickPreviewLink);if(i==23)advancedOptions.addView(advancedPreviewLink);
        }
        ArrayList<View> anchors=new ArrayList<>();collectReadingAnchors(root,anchors);readingAnchors=Collections.unmodifiableList(anchors);
    }
    static int dp(int d){return d;}Draft snapshot(){return new Draft();}View getView(){return root;}void interact(){readingInteraction();}
    //PRODUCTION_PREVIEW
}
