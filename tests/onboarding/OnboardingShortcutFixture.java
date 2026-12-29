import java.util.*;
import java.util.function.Consumer;

/** Production onboarding explicit accessibility shortcut methods with
 * deterministic synthetic Android geometry. No real device/settings. */
public class OnboardingShortcutFixture {
    static final int WELCOME=0,APPEARANCE=1,MIGRATE=2,READY=3;
    static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
    static void equal(Object actual,Object expected,String label){if(!Objects.equals(actual,expected))throw new AssertionError(label+": actual="+actual+" expected="+expected);}
    static Wizard wizard(int page,int width,int height){Ui.clear();Context.manager.explore=false;Wizard w=new Wizard();w.page=page;w.width=width;w.height=height;w.recreate();w.settle();return w;}
    static void anchored(Wizard w,View anchor,int partial){int top=w.scroll.contentTop(anchor);w.scroll.scrollTo(0,top+partial);equal(w.scroll.getScrollY(),top+partial,"fixture scroll is not at bottom clamp");}
    static int relative(Wizard w,View anchor){return w.scroll.contentTop(anchor)-w.scroll.getScrollY();}
    static void assertVisible(View v,String why){Rect r=new Rect();require(v.getGlobalVisibleRect(r)&&r.height()>0,why);}
    static void countFocus(View v,int input,int accessibility,String why){equal(v.focusRequests,input,why+" input requests");equal(v.accessibilityFocusRequests,accessibility,why+" accessibility requests");}
    static void noDestinationClick(Wizard w){equal(w.actionCalls,0,"shortcut does not activate destination action");}
    static void jump(String scenario){
        Wizard w=wizard(MIGRATE,320,640);View target=w.primary;boolean explore=scenario.endsWith("a11y");Context.manager.explore=explore;
        if(scenario.startsWith("fallback")){w.primary.enabled=false;target=w.skip;}
        if(scenario.equals("hidden-primary")){w.primary.setVisibility(View.GONE);target=w.skip;}
        if(scenario.equals("disabled-skip")){w.primary.enabled=false;w.skip.enabled=false;target=null;}
        if(scenario.equals("hidden-skip")){w.primary.enabled=false;w.skip.setVisibility(View.GONE);target=null;}
        if(scenario.equals("ineligible-primary")){w.primary.focusable=false;target=w.primary;}
        if(scenario.equals("hidden-link")){w.jumpToActions.setVisibility(View.GONE);target=null;}
        if(scenario.equals("disabled-link")){w.jumpToActions.enabled=false;target=null;}
        if(scenario.equals("paused")){w.onPause();target=null;}
        if(scenario.equals("touch-mode"))Ui.touchMode=true;
        if(scenario.equals("refused-a11y"))w.primary.declineAccessibility=true;
        if(scenario.equals("detached-target")){w.footer.removeView(w.primary);target=w.skip;}
        w.layoutGeometry();w.scroll.scrollTo(0,0);
        View oldInput=w.row(0);oldInput.requestFocus();int prior=w.scroll.getScrollY();
        w.jumpToActions.performClick();w.settle();
        noDestinationClick(w);
        if(target==null){countFocus(w.primary,0,0,"unavailable primary untouched");countFocus(w.skip,0,0,"unavailable fallback untouched");equal(w.scroll.getScrollY(),prior,"ineligible shortcut cannot scroll");return;}
        countFocus(target,explore||Ui.touchMode?0:1,explore?1:0,"explicit jump chooses only correct focus modality");
        if(!Ui.touchMode)require(explore?oldInput.isFocused():target.isFocused(),"only requested modality changes focus");
        if(explore)require(target.accessibilityFocusWasVisible,"accessibility focus requested on revealed target");
        assertVisible(target,"jump reveals chosen action");
        countFocus(target==w.primary?w.skip:w.primary,0,0,"unchosen action untouched");
    }
    static void preview(String scenario){
        boolean narrow=scenario.startsWith("clip")||scenario.startsWith("large-label")||scenario.equals("touch-mode");boolean explore=scenario.endsWith("a11y");
        Wizard w=wizard(APPEARANCE,320,narrow?110:640);Context.manager.explore=explore;
        OnboardingPersonalization p=w.personalization;TextView link=scenario.startsWith("advanced")?p.advancedPreviewLink:p.quickPreviewLink;
        if(scenario.equals("hidden-link"))link.setVisibility(View.GONE);
        if(scenario.equals("ancestor-hidden")){link=p.advancedPreviewLink;p.advancedOptions.setVisibility(View.GONE);}
        if(scenario.equals("pinned")){w.resize(420,900);w.settle();require(w.previewPinned,"fixture pin active");}
        if(scenario.equals("retired")){w.recreate();w.settle();}
        if(scenario.equals("wrong-page")){w.page=MIGRATE;w.renderAgain();w.settle();}
        if(scenario.equals("disabled-link"))link.enabled=false;
        if(scenario.startsWith("large-label"))p.previewLabel.natural=260;
        if(scenario.equals("touch-mode"))Ui.touchMode=true;
        if(scenario.equals("refused-a11y"))p.previewLabel.declineAccessibility=true;
        w.layoutGeometry();boolean live=!List.of("hidden-link","ancestor-hidden","pinned","retired","wrong-page","disabled-link").contains(scenario);
        if(live){w.scroll.scrollTo(0,w.scroll.contentTop(link));}
        View oldInput=w.row(1);oldInput.requestFocus();int prior=w.scroll.getScrollY();
        link.performClick();w.settle();noDestinationClick(w);
        if(!live){countFocus(p.previewLabel,0,0,"hidden/stale preview shortcut untouched");equal(w.scroll.getScrollY(),prior,"stale/hidden preview shortcut cannot scroll active host");return;}
        countFocus(p.previewLabel,explore||Ui.touchMode?0:1,explore?1:0,"preview moves only current focus modality");
        if(!Ui.touchMode)require(explore?oldInput.isFocused():p.previewLabel.isFocused(),"correct preview focus");
        if(Ui.touchMode){Rect shown=new Rect();require(p.previewPanel.getLocalVisibleRect(shown),"ordinary touch reveals visual preview");equal(shown.top,0,"ordinary touch oversized preview leading art");equal(shown.height(),w.scroll.height,"ordinary touch reveals useful leading viewport");require(p.previewPanel.rectangleRequests>0,"ordinary touch visual preview requested");return;}
        assertVisible(p.previewLabel,"preview label, not panel top, must be visible after click");
        if(explore)require(p.previewLabel.accessibilityFocusWasVisible,"TalkBack target visible when requested");
        Rect visible=new Rect();require(p.previewLabel.getLocalVisibleRect(visible),"label has local visible area");
        if(p.previewLabel.height<=w.scroll.height)equal(visible.height(),p.previewLabel.height,"fit label fully revealed");
        else {equal(visible.top,0,"oversized label leading portion revealed");equal(visible.height(),w.scroll.height,"oversized label utilizes actual viewport");}
        if(p.previewPanel.height<=w.scroll.height){Rect panel=new Rect();require(p.previewPanel.getLocalVisibleRect(panel)&&panel.height()==p.previewPanel.height,"whole fitting panel visible");}
        else {equal(p.previewPanel.rectangleRequests,0,"oversized panel never requested instead of label");}
    }
    static void delayed(String scenario,boolean preview){
        Wizard w=wizard(preview?APPEARANCE:MIGRATE,320,640);Context.manager.explore=true;
        OnboardingPersonalization p=w.personalization;View source=preview?p.quickPreviewLink:w.jumpToActions,target=preview?p.previewLabel:w.primary;
        if(scenario.equals("fallback-replaced")){w.primary.enabled=false;target=w.skip;}
        // Force a real pending adaptive/layout state; target has previous nonzero
        // dimensions but new layout is requested. Setup should wait for measured owner.
        w.screen.requestLayout();w.scroll.requestLayout();w.queueLayout();source.performClick();
        countFocus(target,0,0,"layout-pending shortcut cannot request stale focus");
        List<Runnable> stale=w.captureCallbacks();
        boolean allowed=scenario.equals("valid");
        switch(scenario){
            case "valid":break;
            case "recreate":w.recreate();break;
            case "page":w.page=READY;w.renderAgain();break;
            case "rerender":w.renderAgain();break;
            case "route":w.reviewEditPage=w.page;w.renderAgain();break;
            case "pause":w.onPause();w.onResume();break;
            case "destroy":w.onFragmentDestroy();break;
            case "detached":w.screen.detach();break;
            case "pin":w.width=420;w.height=900;w.screen.width=420;w.screen.height=900;w.adaptNow();break;
            case "hidden-source":source.setVisibility(View.GONE);break;
            case "disabled-source":source.enabled=false;break;
            case "hidden-target":target.setVisibility(View.GONE);break;
            case "disabled-target":target.enabled=false;break;
            case "fallback-replaced":w.primary.enabled=true;break;
            case "touch":w.screen.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN));w.screen.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_UP));break;
            case "touch-move":w.screen.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_MOVE));break;
            case "user-rect":w.scroll.requestChildRectangleOnScreen(w.row(12),new Rect(0,0,320,w.row(12).height),true);break;
            case "wheel":w.screen.dispatchGenericMotionEvent(new MotionEvent(MotionEvent.ACTION_SCROLL));break;
            case "key":w.screen.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN));break;
            case "a11y-scroll":w.scroll.performAccessibilityAction(4096,new Bundle());break;
            case "direct-action":w.primary.performClick();break;
            case "choice":p.interact();break;
            default:throw new AssertionError(scenario);
        }
        w.settle();for(Runnable task:stale)task.run();w.settle();
        countFocus(target,0,allowed?1:0,"pending shortcut settles exactly once only for original live user intent");
        if(allowed){require(target.accessibilityFocusWasVisible,"deferred target visible when accessibility focused");assertVisible(target,"deferred reveals measured target");}
        if(scenario.equals("fallback-replaced"))countFocus(w.primary,0,0,"old pending fallback cannot retarget primary");
        if(!scenario.equals("direct-action"))noDestinationClick(w);
    }
    static void supersede(){
        Wizard w=wizard(APPEARANCE,320,640);Context.manager.explore=true;OnboardingPersonalization p=w.personalization;
        w.scroll.requestLayout();w.screen.requestLayout();p.quickPreviewLink.performClick();List<Runnable> stale=w.captureCallbacks();w.jumpToActions.performClick();w.settle();for(Runnable r:stale)r.run();w.settle();
        countFocus(p.previewLabel,0,0,"new explicit shortcut supersedes former target");countFocus(w.primary,0,1,"new target receives focus once");noDestinationClick(w);
    }
    static void noMeasure(boolean preview){
        Wizard w=wizard(preview?APPEARANCE:MIGRATE,320,640);Context.manager.explore=true;
        View source=preview?w.personalization.quickPreviewLink:w.jumpToActions,target=preview?w.personalization.previewLabel:w.primary;
        w.screen.requestLayout();w.scroll.requestLayout();source.performClick();List<Runnable> stale=w.captureCallbacks();
        for(int i=0;i<30;i++)w.screen.observer.dispatch();
        w.settle();for(Runnable task:stale)task.run();w.settle();countFocus(target,0,0,"unmeasured shortcut expires; no late focus");noDestinationClick(w);
    }
    static void reentrant(String type){
        Wizard w=wizard(APPEARANCE,320,640);Context.manager.explore=!type.equals("input");
        OnboardingPersonalization p=w.personalization;View target=p.previewLabel;w.scroll.scrollTo(0,w.scroll.contentTop(p.quickPreviewLink));
        Runnable newer=()->{w.page=MIGRATE;w.renderAgain();};
        if(type.equals("rect")){Ui.watchedRectangle=p.previewPanel;Ui.rectangleHook=newer;}
        if(type.equals("input")){Ui.watchedFocus=target;Ui.focusHook=newer;}
        if(type.equals("a11y")){Ui.watchedAccessibility=target;Ui.accessibilityHook=newer;}
        p.quickPreviewLink.performClick();w.settle();equal(w.page,MIGRATE,"reentrant shortcut witness actually changed page");
        if(type.equals("rect"))countFocus(target,0,0,"reveal callback superseded owner before focus");
        else countFocus(target,type.equals("input")?1:0,type.equals("a11y")?1:0,"only initiated focus may run before reentrant invalidation");
        equal(w.primary.accessibilityFocusRequests,0,"no stale callback focuses new page action");noDestinationClick(w);
    }
    static void hostGuard(String reason,boolean preview,boolean delayed){
        Wizard w=wizard(preview?APPEARANCE:MIGRATE,320,640);Context.manager.explore=true;
        View source=preview?w.personalization.quickPreviewLink:w.jumpToActions,target=preview?w.personalization.previewLabel:w.primary;
        Activity old=w.activity;
        if(delayed){w.scroll.requestLayout();source.performClick();require(w.pendingShortcutReveal!=null,"fixture admitted exact live host shortcut");}
        switch(reason){
            case "null":w.activity=null;break;
            case "finishing":old.finishing=true;break;
            case "destroyed":old.destroyed=true;break;
            case "covered":w.lastFragment=false;break;
            case "removing":w.removing=true;break;
            case "replaced":w.activity=new Activity();break;
            default:throw new AssertionError(reason);
        }
        if(!delayed)source.performClick();
        w.settle();
        countFocus(target,0,0,"ineligible or replaced Activity/fragment never focuses");
        equal(target.rectangleRequests,0,"ineligible or replaced owner never requests reveal");
        require(w.pendingShortcutReveal==null&&w.shortcutRevealListener==null,"obsolete request retired");
        noDestinationClick(w);
    }
    static void zeroViewport(boolean preview){
        Wizard w=wizard(preview?APPEARANCE:MIGRATE,320,640);View source=preview?w.personalization.quickPreviewLink:w.jumpToActions,target=preview?w.personalization.previewLabel:w.primary;
        // A measured scroll view may have no usable content viewport after padding/insets.
        w.scroll.setPadding(0,w.scroll.height,0,0);w.layoutGeometry();require(w.scroll.height>0,"fixture positive measured height");
        source.performClick();w.settle();countFocus(target,0,0,"no usable viewport means no keyboard focus");equal(target.rectangleRequests,0,"no usable viewport means no reveal");noDestinationClick(w);
    }
    static void focusableReentry(String reason){
        Wizard w=wizard(MIGRATE,320,640);View target=w.primary;target.focusable=false;
        Ui.watchedFocusable=target;Ui.focusableHook=()->{
            switch(reason){
                case "page":w.page=READY;w.renderAgain();break;
                case "activity":w.activity=new Activity();break;
                case "covered":w.lastFragment=false;break;
            }
        };
        w.jumpToActions.performClick();w.settle();require(Ui.watchedFocusable==null,"actual setFocusable reentrancy exercised");
        countFocus(target,0,0,"setFocusable reentrancy invalidates before actual requestFocus");equal(target.rectangleRequests,0,"stale owner no reveal after reentrant focusability");noDestinationClick(w);
    }
    static void managerChanged(boolean panel){
        Wizard w=wizard(APPEARANCE,320,panel?640:110);Context.manager.explore=true;
        OnboardingPersonalization p=w.personalization;w.scroll.scrollTo(0,w.scroll.contentTop(p.quickPreviewLink));
        Ui.watchedRectangle=panel?p.previewPanel:p.previewLabel;Ui.rectangleHook=()->Context.manager.explore=false;
        p.quickPreviewLink.performClick();w.settle();require(!Context.manager.explore&&Ui.watchedRectangle==null,"real reveal stage changed touch exploration service state");
        countFocus(p.previewLabel,0,0,"exploration turned off during reveal: no stale accessibility focus or fallback input");noDestinationClick(w);
    }
    static void partiallyClipped(String reason){
        boolean fit=reason.equals("fit-clipped"),accepted=reason.equals("accepted")||reason.equals("threshold");
        Wizard w=wizard(APPEARANCE,320,110);Context.manager.explore=true;OnboardingPersonalization p=w.personalization;
        if(!fit)p.previewLabel.natural=260;
        w.layoutGeometry();w.scroll.scrollTo(0,w.scroll.contentTop(p.quickPreviewLink));
        Ui.clippedView=p.previewLabel;Ui.localClip=new Rect(0,reason.equals("trailing")?1:0,320,
                switch(reason){case "accepted"->72;case "threshold"->48;case "insufficient"->47;case "trailing"->90;case "fit-clipped"->p.previewLabel.height-1;case "invisible"->0;default->throw new AssertionError(reason);});
        p.quickPreviewLink.performClick();w.settle();equal(p.previewLabel.rectangleRequests,1,"bounded leading reveal actually attempted");
        countFocus(p.previewLabel,0,accepted?1:0,"accessibility focus only when fitting label fully shown or oversized useful leading portion visible");
        noDestinationClick(w);
    }
    static void focusEvent(String reason){
        Wizard w=wizard(APPEARANCE,320,640);Context.manager.explore=true;
        OnboardingPersonalization p=w.personalization;
        if(reason.equals("passive")){
            anchored(w,w.row(6),12);int prior=w.scroll.getScrollY();w.recreate();Ui.drain();w.layoutGeometry();require(w.pendingReadingPosition!=null,"fixture has only passive reading anchor");
            require(w.screen.onRequestSendAccessibilityEvent(w.scroll,new AccessibilityEvent(AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)),"focus event accepted");
            require(w.pendingReadingPosition!=null,"ordinary TalkBack focus doesn't cancel passive reading position");w.settle();equal(w.scroll.getScrollY(),prior,"passive reading restored unchanged");return;
        }
        LinearLayout old=w.screen;ScrollView oldScroll=w.scroll;
        if(reason.equals("stale-owner")){w.recreate();w.settle();p=w.personalization;}
        View target=w.primary;w.scroll.requestLayout();w.jumpToActions.performClick();Object initial=w.pendingShortcutReveal;require(initial!=null,"fixture pending explicit shortcut");
        if(reason.equals("own")){
            Ui.afterAccessibilityEvent=()->require(w.pendingShortcutReveal==initial,"own focus event does not retire accepted in-flight token");
            w.settle();equal(Ui.ownFocusEvents,1,"actual own accessibility event emitted and accepted");countFocus(target,0,1,"own explicit focus completes once");require(w.pendingShortcutReveal==null,"own token retired after actual completion");return;
        }
        if(reason.equals("own-newer")){
            final OnboardingPersonalization exact=p;Ui.watchedA11yEventOwner=w.screen;Ui.a11yEventHook=()->exact.quickPreviewLink.performClick();
            w.settle();countFocus(target,0,1,"first actual focus issued");countFocus(p.previewLabel,0,1,"newer shortcut after own focus preserved");require(w.pendingShortcutReveal==null,"both actual tokens retired");return;
        }
        if(reason.equals("refused"))Ui.accessibilityEventsAccepted=false;
        if(reason.equals("reentrant-newer")){final OnboardingPersonalization exact=p;Ui.watchedA11yEventOwner=w.screen;Ui.a11yEventHook=()->exact.quickPreviewLink.performClick();}
        int eventType=reason.equals("other")?AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED:AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED;
        int before=w.scroll.getScrollY();boolean accepted=(reason.equals("stale-owner")?old:w.screen).onRequestSendAccessibilityEvent(reason.equals("stale-owner")?oldScroll:w.scroll,new AccessibilityEvent(eventType));
        equal(accepted,!reason.equals("refused"),"super event acceptance propagated exactly");equal(w.scroll.getScrollY(),before,"new already-visible accessibility focus requires no rectangle scroll");
        if(reason.equals("newer"))require(w.pendingShortcutReveal==null,"accepted newer focus cancels pending shortcut synchronously");
        else if(reason.equals("reentrant-newer"))require(w.pendingShortcutReveal!=null&&w.pendingShortcutReveal!=initial,"exact newer request survives reentrant event delivery");
        else require(w.pendingShortcutReveal==initial,"refused/unrelated/stale-host event keeps live pending shortcut");
        Ui.accessibilityEventsAccepted=true;w.settle();countFocus(target,0,reason.equals("newer")||reason.equals("reentrant-newer")?0:1,"only still-authorized shortcut transfers focus");
        countFocus(p.previewLabel,0,reason.equals("reentrant-newer")?1:0,"new explicit target preserved only when actually requested");noDestinationClick(w);
    }
    static void navigationOwner(String reason,boolean preview,boolean delayed){
        Wizard w=wizard(preview?APPEARANCE:MIGRATE,320,640);Context.manager.explore=true;
        View source=preview?w.personalization.quickPreviewLink:w.jumpToActions,target=preview?w.personalization.previewLabel:w.primary;
        HostActivity host=null;boolean accepted=reason.equals("host-allow")||reason.equals("dialog-hidden");
        if(reason.startsWith("host-")){host=new HostActivity();host.expected=w;w.activity=host;}
        if(delayed){w.scroll.requestLayout();source.performClick();require(w.pendingShortcutReveal!=null,"fixture admitted unobscured exact owner");}
        switch(reason){
            case "host-allow":break;
            case "host-deny":host.allow=false;break;
            case "host-throw":host.throwing=true;break;
            case "sheet":w.sheets=true;break;
            case "dialog-showing":w.visibleDialog=new Dialog(true);break;
            case "dialog-hidden":w.visibleDialog=new Dialog(false);break;
            default:throw new AssertionError(reason);
        }
        if(!delayed)source.performClick();w.settle();
        countFocus(target,0,accepted?1:0,"current unobscured host admission and receipt guard");
        if(!accepted)equal(target.rectangleRequests,0,"obscured/failed host guard never reveals");
        if(host!=null)require(host.calls>0,"actual Host contract evaluated");
        require(w.pendingShortcutReveal==null&&w.shortcutRevealListener==null,"terminal owner guard cleans listener");noDestinationClick(w);
    }
    static void obscuredDuringReveal(){
        Wizard w=wizard(APPEARANCE,320,640);Context.manager.explore=true;
        HostActivity host=new HostActivity();host.expected=w;w.activity=host;OnboardingPersonalization p=w.personalization;
        w.scroll.scrollTo(0,w.scroll.contentTop(p.quickPreviewLink));Ui.watchedRectangle=p.previewPanel;Ui.rectangleHook=()->host.allow=false;
        p.quickPreviewLink.performClick();w.settle();require(!host.allow,"actual panel reveal reentry obscured owner");countFocus(p.previewLabel,0,0,"host guard rechecked after reveal before focus");noDestinationClick(w);
    }
    static void enablement(){
        Wizard w=wizard(MIGRATE,320,640);require(w.jumpToActions.isShown()&&w.jumpToActions.enabled,"inline jump initially available");
        w.primary.enabled=false;w.skip.enabled=false;w.updateChrome();require(!w.jumpToActions.enabled&&w.jumpToActions.alpha<1f,"both unavailable disables and dims shortcut without topology change");
        w.skip.enabled=true;w.updateChrome();require(w.jumpToActions.enabled&&w.jumpToActions.alpha==1f,"valid fallback reenables shortcut immediately");
        w.skip.setVisibility(View.GONE);w.updateChrome();require(!w.jumpToActions.enabled,"hidden fallback not eligible");
        w.primary.enabled=true;w.updateChrome();require(w.jumpToActions.enabled,"primary availability restores jump");
        w.resize(420,750);w.settle();require(!w.jumpToActions.isShown(),"pinned actions need no shortcut");w.jumpToActions.performClick();w.settle();countFocus(w.primary,0,0,"retained pinned link callback quiet");
        noDestinationClick(w);
    }
    static void passive(){Wizard w=wizard(APPEARANCE,320,640);Context.manager.explore=true;anchored(w,w.row(6),12);w.recreate();w.settle();w.resize(420,900);w.settle();countFocus(w.primary,0,0,"passive layout not a shortcut");countFocus(w.personalization.previewLabel,0,0,"passive preview no focus");noDestinationClick(w);}
    public static void main(String[] args){String[] a=args[0].split(":");switch(a[0]){
        case "jump":jump(a[1]);break;case "preview":preview(a[1]);break;case "delay-jump":delayed(a[1],false);break;case "delay-preview":delayed(a[1],true);break;case "supersede":supersede();break;case "unmeasured":noMeasure(a[1].equals("preview"));break;case "reentrant":reentrant(a[1]);break;case "host-jump":hostGuard(a[1],false,a[2].equals("delayed"));break;case "host-preview":hostGuard(a[1],true,a[2].equals("delayed"));break;
        case "zero-viewport":zeroViewport(a[1].equals("preview"));break;case "focusable-reentry":focusableReentry(a[1]);break;case "manager-change":managerChanged(a[1].equals("panel"));break;case "partial":partiallyClipped(a[1]);break;
        case "focus-event":focusEvent(a[1]);break;case "navigation-jump":navigationOwner(a[1],false,a[2].equals("delayed"));break;case "navigation-preview":navigationOwner(a[1],true,a[2].equals("delayed"));break;
        case "obscured-during-reveal":obscuredDuringReveal();break;case "enablement":enablement();break;case "passive":passive();break;default:throw new AssertionError(args[0]);}}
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
    void queueLayout(){queueAdaptiveLayout();}
    void testRestoreFocus(View focus,View container,View owner,int generation,boolean pinned){restoreMovedInputFocus(focus,container,owner,generation,pinned);}
    List<Runnable> captureCallbacks(){ArrayList<Runnable> out=new ArrayList<>();for(Ui.Event e:Ui.q)out.add(e.task);screen.captureListeners(out);return out;}
    void settle(){for(int i=0;i<12;i++){layout();Ui.drain();layout();if(Ui.empty())break;}layout();}
    //PRODUCTION_RENDER
    //PRODUCTION_ADAPTIVE
}
class Activity {boolean finishing,destroyed;boolean isFinishing(){return finishing;}boolean isDestroyed(){return destroyed;}}
class HostActivity extends Activity implements OnboardingPickerOrigin.Host {boolean allow=true,throwing;int calls;BaseFragment expected;public boolean allowsOnboardingPickerResult(BaseFragment owner){calls++;if(throwing)throw new IllegalStateException("synthetic host failure");return allow&&owner==expected;}}
class Dialog{final boolean showing;Dialog(boolean showing){this.showing=showing;}boolean isShowing(){return showing;}}
class BaseFragment {View fragmentView;boolean isPaused,isFinished,removing,lastFragment=true,sheets;Dialog visibleDialog;static boolean hasSheets(BaseFragment owner){return owner.sheets;}Dialog getVisibleDialog(){return visibleDialog;}Activity activity=new Activity();Activity getParentActivity(){return activity;}boolean isRemovingFromStack(){return removing;}boolean isLastFragment(){return lastFragment;}public void onPause(){isPaused=true;}public void onResume(){isPaused=false;}public void onFragmentDestroy(){isFinished=true;}}
class OnboardingPickerOrigin{interface Host{boolean allowsOnboardingPickerResult(BaseFragment owner);}Object currentActivity(){return null;}}
class Context{static final String ACCESSIBILITY_SERVICE="accessibility";static final AccessibilityManager manager=new AccessibilityManager();Object getSystemService(String key){return manager;}}
class AccessibilityManager{boolean explore;boolean isTouchExplorationEnabled(){return explore;}boolean isEnabled(){return explore;}}
class Gravity{static final int CENTER=17;}
class R{static class string{static final int OBSeeLivePreview=1;}}
class ExpressiveStyle{int text,surface,outline;static Object button(int a,int b,int c){return new Object();}}
class Resources {final Configuration configuration=new Configuration();final DisplayMetrics metrics=new DisplayMetrics();Configuration getConfiguration(){return configuration;}DisplayMetrics getDisplayMetrics(){return metrics;}}
class DisplayMetrics{float density=1f;}
class Configuration {float fontScale=1f;}
class Rect {int left,top,right,bottom;Rect(){}Rect(int l,int t,int r,int b){set(l,t,r,b);}void set(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;}int height(){return bottom-top;}int width(){return right-left;}boolean isEmpty(){return right<=left||bottom<=top;}Rect(Rect other){set(other.left,other.top,other.right,other.bottom);}boolean contains(Rect other){return left<=other.left&&top<=other.top&&right>=other.right&&bottom>=other.bottom;}boolean intersect(int l,int t,int r,int b){int nl=Math.max(left,l),nt=Math.max(top,t),nr=Math.min(right,r),nb=Math.min(bottom,b);if(nl>=nr||nt>=nb)return false;set(nl,nt,nr,nb);return true;}void offset(int x,int y){left+=x;right+=x;top+=y;bottom+=y;}}
class Ui {
    static class Event{final View owner;final Runnable task;Event(View v,Runnable r){owner=v;task=r;}}
    static final ArrayList<Event> q=new ArrayList<>();static View watchedRemoval,focusFallback,watchedFocus,watchedMeasure;static Runnable onRemoval,focusHook,measureHook,rectangleHook,accessibilityHook,focusableHook;static View watchedRectangle,watchedAccessibility,watchedFocusable,clippedView;static Rect localClip;static boolean accessibilityEventsAccepted;static int ownFocusEvents;static Runnable afterAccessibilityEvent,a11yEventHook;static View watchedA11yEventOwner;static boolean touchMode;
    static void clear(){q.clear();watchedRemoval=focusFallback=watchedFocus=watchedMeasure=null;onRemoval=focusHook=measureHook=rectangleHook=accessibilityHook=focusableHook=null;watchedRectangle=watchedAccessibility=watchedFocusable=clippedView=null;localClip=null;touchMode=false;accessibilityEventsAccepted=true;ownFocusEvents=0;afterAccessibilityEvent=a11yEventHook=null;watchedA11yEventOwner=null;}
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
class AccessibilityEvent{static final int TYPE_VIEW_ACCESSIBILITY_FOCUSED=32768,TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED=65536;final int type;AccessibilityEvent(int type){this.type=type;}int getEventType(){return type;}}
class AccessibilityNodeInfo{String className;void setClassName(String v){className=v;}static final int ACTION_SCROLL_FORWARD=4096,ACTION_SCROLL_BACKWARD=8192,ACTION_SCROLL_UP=16908344,ACTION_SCROLL_DOWN=16908346,ACTION_ACCESSIBILITY_FOCUS=64;static class AccessibilityAction{static final AccessibilityAction ACTION_SCROLL_UP=new AccessibilityAction(16908344),ACTION_SCROLL_DOWN=new AccessibilityAction(16908346),ACTION_SHOW_ON_SCREEN=new AccessibilityAction(16908342);final int id;AccessibilityAction(int id){this.id=id;}int getId(){return id;}}}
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
    boolean attached=true,layoutRequested=true,focused,enabled=true,focusable=true,clickable=true;int focusRequests,accessibilityFocusRequests;boolean accessibilityFocusWasVisible,focusableInTouchMode,declineAccessibility;float alpha=1f;int rectangleRequests;final ArrayList<Rect> requestedRectangles=new ArrayList<>();ViewGroup parent;OnClickListener click;final ViewTreeObserver observer=new ViewTreeObserver();final Context context=new Context();final Resources resources=new Resources();String pane="";
    View(){this(0);}View(int natural){this.natural=natural;}
    static class MeasureSpec{static final int EXACTLY=1,UNSPECIFIED=0;static int makeMeasureSpec(int size,int mode){return size;}static int getSize(int spec){return spec;}}
    Context getContext(){return context;}Resources getResources(){return resources;}
    ViewGroup getParent(){return parent;}View getRootView(){View v=this;while(v.parent!=null)v=v.parent;return v;}ViewTreeObserver getViewTreeObserver(){return observer;}int getTop(){return top;}int getBottom(){return top+height;}int getLeft(){return 0;}int getRight(){return width;}float getY(){return top;}float getTranslationY(){return 0f;}float getAlpha(){return alpha;}void setAlpha(float a){alpha=a;}int getHeight(){return height;}int getWidth(){return width;}int getMeasuredHeight(){return measuredHeight;}
    int getPaddingTop(){return padTop;}int getPaddingBottom(){return padBottom;}int getPaddingLeft(){return padLeft;}int getPaddingRight(){return padRight;}
    void setPadding(int l,int t,int r,int b){padLeft=l;padTop=t;padRight=r;padBottom=b;requestLayout();}
    interface OnClickListener{void onClick(View v);}void setOnClickListener(OnClickListener c){click=c;}void performClick(){if(click!=null)click.onClick(this);}boolean isEnabled(){return enabled;}void setEnabled(boolean b){enabled=b;}boolean isClickable(){return clickable;}void setClickable(boolean b){clickable=b;}boolean isFocusable(){return focusable;}void setFocusable(boolean b){focusable=b;if(this==Ui.watchedFocusable&&Ui.focusableHook!=null){Runnable hook=Ui.focusableHook;Ui.watchedFocusable=null;Ui.focusableHook=null;hook.run();}}void setFocusableInTouchMode(boolean b){focusableInTouchMode=b;if(b)focusable=true;}boolean isFocusableInTouchMode(){return focusableInTouchMode;}boolean isInTouchMode(){return Ui.touchMode;}void setGravity(int g){}void setMinHeight(int h){natural=Math.max(h,natural);}void setPaddingRelative(int a,int b,int c,int d){setPadding(a,b,c,d);}void setBackground(Object x){}static class AccessibilityDelegate {public void onInitializeAccessibilityNodeInfo(View host,AccessibilityNodeInfo info){}}void setAccessibilityDelegate(AccessibilityDelegate d){}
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
    View findFocus(){return focused?this:null;}void clearFocusTree(){focused=false;}boolean isFocused(){return focused;}boolean hasFocus(){return findFocus()!=null;}boolean requestFocus(){focusRequests++;if(!enabled||!focusable||Ui.touchMode&&!focusableInTouchMode)return false;getRootView().clearFocusTree();focused=true;for(ViewGroup par=parent;par!=null;par=par.parent)if(par instanceof ScrollView s){if(s.isLayoutRequested())s.pendingFocus=this;else s.revealFocus(this);break;}if(this==Ui.watchedFocus&&Ui.focusHook!=null){Runnable hook=Ui.focusHook;Ui.watchedFocus=null;Ui.focusHook=null;hook.run();}return true;}
    boolean requestRectangleOnScreen(Rect rect,boolean immediate){
        rectangleRequests++;requestedRectangles.add(new Rect(rect.left,rect.top,rect.right,rect.bottom));
        if(this==Ui.watchedRectangle&&Ui.rectangleHook!=null){Runnable hook=Ui.rectangleHook;Ui.watchedRectangle=null;Ui.rectangleHook=null;hook.run();}
        for(ViewGroup par=parent;par!=null;par=par.parent)if(par instanceof ScrollView s){boolean moved=s.requestChildRectangleOnScreen(this,rect,immediate);rect.offset(0,s.contentTop(this));return moved;}
        return false;
    }
    String getAccessibilityPaneTitle(){return pane;}void setAccessibilityPaneTitle(CharSequence s){pane=s.toString();}
    void getDrawingRect(Rect out){out.set(0,0,width,height);}
    boolean getLocalVisibleRect(Rect r){if(!getGlobalVisibleRect(r))return false;int[] xy=new int[2];getLocationOnScreen(xy);r.offset(-xy[0],-xy[1]);if(this==Ui.clippedView&&Ui.localClip!=null){Rect c=Ui.localClip;return r.intersect(c.left,c.top,c.right,c.bottom);}return true;}
    boolean getGlobalVisibleRect(Rect r){if(!isShown())return false;int[] xy=new int[2];getLocationOnScreen(xy);r.set(xy[0],xy[1],xy[0]+width,xy[1]+height);for(View p=parent;p!=null;p=p.parent){if(p instanceof ScrollView||p.parent==null){int[] parentXY=new int[2];p.getLocationOnScreen(parentXY);if(!r.intersect(parentXY[0],parentXY[1],parentXY[0]+p.width,parentXY[1]+p.height))return false;}}return !r.isEmpty();}
    void getLocationOnScreen(int[] xy){int y=0;for(View v=this;v!=null;v=v.parent){y+=v.top;if(v.parent instanceof ScrollView)y-=((ScrollView)v.parent).scrollY;}xy[0]=0;xy[1]=y;}
    boolean dispatchTouchEvent(MotionEvent event){return true;}boolean onTouchEvent(MotionEvent event){return true;}
    boolean dispatchGenericMotionEvent(MotionEvent event){return true;}boolean onGenericMotionEvent(MotionEvent event){return true;}
    boolean dispatchKeyEvent(KeyEvent event){return true;}boolean performAccessibilityAction(int action,Bundle args){if(action==AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS){accessibilityFocusRequests++;accessibilityFocusWasVisible=getGlobalVisibleRect(new Rect());if(this==Ui.watchedAccessibility&&Ui.accessibilityHook!=null){Runnable hook=Ui.accessibilityHook;Ui.watchedAccessibility=null;Ui.accessibilityHook=null;hook.run();}if(accessibilityFocusWasVisible&&!declineAccessibility){
            // A successful real ACTION_ACCESSIBILITY_FOCUS emits a focus event
            // through the parent hierarchy; root's actual override must not
            // treat its own in-flight event as a newer user request.
            boolean accepted=true;View child=this;for(ViewGroup par=parent;par!=null&&accepted;child=par,par=par.parent)accepted=par.onRequestSendAccessibilityEvent(child,new AccessibilityEvent(AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED));
            if(accepted){Ui.ownFocusEvents++;if(Ui.afterAccessibilityEvent!=null){Runnable hook=Ui.afterAccessibilityEvent;Ui.afterAccessibilityEvent=null;hook.run();}}
        }return accessibilityFocusWasVisible&&!declineAccessibility;}return true;}
    void invalidate(){}void postInvalidateOnAnimation(){invalidate();}
    void requestLayoutIfNeeded(){requestLayout();}

}
class ViewGroup extends View{
    final List<View> children=new ArrayList<>();
    static class LayoutParams{int width,height;LayoutParams(int w,int h){width=w;height=h;}}
    ViewGroup(){super();}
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
    public boolean onRequestSendAccessibilityEvent(View child,AccessibilityEvent event){if(this==Ui.watchedA11yEventOwner&&Ui.a11yEventHook!=null){Runnable hook=Ui.a11yEventHook;Ui.watchedA11yEventOwner=null;Ui.a11yEventHook=null;hook.run();}return Ui.accessibilityEventsAccepted;}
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
        revealBounds(contentTop(child),child.height);
    }
    boolean requestChildRectangleOnScreen(View child,Rect rectangle,boolean immediate){
        int y=contentTop(child)+rectangle.top,old=scrollY;
        revealBounds(y,rectangle.height());
        return old!=scrollY;
    }
    // Approximate Android ScrollView's computeScrollDeltaToGetChildRectOnScreen:
    // when an oversized rectangle is above/below, align its trailing/leading edge
    // respectively. Both edges outside leaves current position. No fading edges.
    void revealBounds(int top,int childHeight){int bottom=top+childHeight,viewTop=scrollY+padTop,viewBottom=scrollY+height-padBottom,available=viewBottom-viewTop;
        if(bottom>viewBottom&&top>viewTop)scrollTo(0,scrollY+(childHeight>available?top-viewTop:bottom-viewBottom));
        else if(top<viewTop&&bottom<viewBottom)scrollTo(0,scrollY+(childHeight>available?bottom-viewBottom:top-viewTop));}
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
    final LinearLayout root=new LinearLayout(),previewPanel=new LinearLayout(),advancedOptions=new LinearLayout(),appearanceOptions=new LinearLayout(),shapeOptions=new LinearLayout();final View preview=new View();final TextView previewLabel=new TextView(24),quickPreviewLink,advancedPreviewLink;final Context context;final ExpressiveStyle colors=new ExpressiveStyle();final List<View> rows=new ArrayList<>(),readingAnchors;Runnable readingInteractionCallback,onDraftChanged;java.util.function.Consumer<View> previewReturnCallback;
    OnboardingPersonalization(Context context,Object provider,Draft draft,Object host){this(context,provider,draft);}
    OnboardingPersonalization(Context context,Object provider,Draft draft){
        this.context=context;previewPanel.addView(preview,new LinearLayout.LayoutParams(-1,PREVIEW_COMPACT_DP));
        previewPanel.addView(previewLabel,new LinearLayout.LayoutParams(-1,-2));root.addView(previewPanel);
        quickPreviewLink=previewReturn(root);root.removeView(quickPreviewLink);advancedPreviewLink=previewReturn(advancedOptions);advancedOptions.removeView(advancedPreviewLink);
        for(int i=0;i<24;i++){if(i==8)root.addView(advancedOptions);if(i==12)advancedOptions.addView(appearanceOptions);
            LinearLayout lane=i<8?root:i<12?advancedOptions:appearanceOptions;View row=new View(60);rows.add(row);lane.addView(row);
            if(i==2)root.addView(quickPreviewLink);if(i==23)advancedOptions.addView(advancedPreviewLink);
        }
        ArrayList<View> anchors=new ArrayList<>();collectReadingAnchors(root,anchors);readingAnchors=Collections.unmodifiableList(anchors);
    }
    TextView label(String t,int size,int color,boolean bold){return new TextView(40);}String getString(int id){return "Preview";}void add(LinearLayout parent,View child,int margin){parent.addView(child);}
    static int dp(int d){return d;}Draft snapshot(){return new Draft();}View getView(){return root;}void interact(){readingInteraction();}
    //PRODUCTION_PREVIEW
}
