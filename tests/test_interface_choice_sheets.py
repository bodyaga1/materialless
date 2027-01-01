"""Five interface settings use the expressive edge-to-edge choice sheet; other dialogs do not."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

MAIN = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless"


def test_interface_entrypoints_and_sheet_geometry():
    activity = (MAIN / "settings/MateriallessSettingsActivity.java").read_text()
    helper = java_block(activity, "private void showInterfaceChoice(")
    assert "BuiltInFeatures.expressiveSettings()" in helper
    assert "ExpressiveChoiceSheet.create(" in helper and "createSingleChoiceDialog" in helper
    assert "getParentActivity() == null" in helper
    for name in ("chooseCardSize", "chooseScrollBlurStrength", "choosePlateStyle", "chooseSplashSpeed", "chooseMusicPlayerStyle"):
        method = java_block(activity, "private void " + name + "()")
        assert "showInterfaceChoice(" in method
        assert "this::" + name in activity
    assert "ExpressiveChoiceDialog.create(" in java_block(activity, "private void chooseLongRoundDuration(")
    host = (MAIN / "settingslist/ExpressiveActionSheet.java").read_text()
    for part in ("fullWidth = true", "occupyNavigationBar = true", "drawNavigationBar = false",
                 "backgroundPaddingLeft = backgroundPaddingTop = 0", "shape(colors.surface, 40, 0)"):
        assert part in host
    sheet = (MAIN / "settingslist/ExpressiveChoiceSheet.java").read_text()
    assert "new ExpressiveActionSheet(context, provider, title)" in sheet
    assert "new ExpressiveStyle(provider)" in sheet
    assert "button.setSelected(active)" in sheet and "active ? colors.primary" in sheet
    assert "setCompoundDrawables" not in sheet and "setCompoundDrawablePadding" not in sheet
    assert "baseline_check_24" not in sheet
    assert "sheet.dismiss();\n                onChoice.accept(choice);" in sheet
    assert "LocaleController.getString(R.string.Cancel), 16, colors.primary, true" in sheet
    assert "cancel.setFocusable(true)" in sheet and "sheet.addContentView(cancel)" in sheet
    assert "shape(Color.TRANSPARENT, 20, 20)" in sheet
    assert "sheet.isDismissed()" in sheet


@pytest.mark.skipif(not shutil.which("java"), reason="Java required")
def test_choice_sheet_select_and_cancel(tmp_path):
    source = (MAIN / "settingslist/ExpressiveChoiceSheet.java").read_text()
    create = java_block(source, "public static ExpressiveActionSheet create(")
    host = (MAIN / "settingslist/ExpressiveActionSheet.java").read_text()
    bottom = (MAIN.parent.parent / "org/telegram/ui/ActionBar/BottomSheet.java").read_text()
    policy = java_block(host, "public void prioritizeContentScrolling(")
    if "void prioritizeContentScrollingWhenOverflowing()" in host:
        fields = "private boolean adaptiveContentScrolling, overflowPriority, defaultNestedScrolling;"
        assert fields in host
        policy += "\n" + fields + "\n" + "\n".join(java_block(host, name) for name in (
            "void prioritizeContentScrollingWhenOverflowing()", "private void updateAdaptiveContentScrolling()",
            "public boolean dispatchTouchEvent(MotionEvent event)"))
    intercept = java_block(bottom, "public boolean onInterceptTouchEvent(MotionEvent event)")
    nested = "\n".join(java_block(bottom, method).replace("@NonNull ", "") for method in (
        "public boolean onStartNestedScroll(", "public void onNestedScrollAccepted(",
        "public void onNestedScroll(@NonNull View target", "public void onStopNestedScroll("))
    claim_start = bottom.index("if (!disableScroll && maybeStartTracking && !startedTracking && (dy > 0")
    claim_end = bottom.index("} else if (ev == null", claim_start)
    claim = bottom[claim_start:claim_end].rstrip()
    # The host models an already delivered DOWN inside the sheet; this exact MOVE branch
    # and final interception predicate are sufficient to test ownership of the first drag.
    return_gate = next(line.strip() for line in bottom.splitlines() if "return (!intercept && maybeStartTracking)" in line)
    dismiss = java_block(bottom, "private void checkDismiss(")
    dismiss_decision = dismiss[dismiss.index("float translationY"):dismiss.index("} else {")] + "}"
    probe = tmp_path / "ChoiceSheetProbe.java"
    probe.write_text("""import java.util.*;
import java.util.function.IntConsumer;
class ChoiceSheetProbe {
    static int dp(int d){return d;}
    static class Context {Resources getResources(){return new Resources();}}
    static class Resources {Drawable getDrawable(int id){return new Drawable();}}
    static class Drawable {int tint; Drawable mutate(){return this;}void setTint(int c){tint=c;}void setBounds(int a,int b,int c,int d){}}
    static class ColorStateList {
        final int value; ColorStateList(int value){this.value=value;}
        static ColorStateList valueOf(int value){return new ColorStateList(value);}
    }
    static class GradientDrawable extends Drawable {
        final int color,top,bottom;
        GradientDrawable(int color,int top,int bottom){this.color=color;this.top=top;this.bottom=bottom;}
    }
    static class RippleDrawable extends Drawable {
        final ColorStateList rippleColor; final GradientDrawable content,mask;
        RippleDrawable(ColorStateList color,Drawable content,Drawable mask){
            rippleColor=color;this.content=(GradientDrawable)content;this.mask=(GradientDrawable)mask;
        }
        int visibleFeedbackAlpha(boolean focused,boolean pressed){
            if(!focused&&!pressed)return 0;
            int maskAlpha=(mask==null?content.color:mask.color)>>>24;
            return (rippleColor.value>>>24)*maskAlpha/255;
        }
    }
    static class R {static class drawable {static final int baseline_check_24=1;} static class string {static final int Cancel=2;}}
    static class LocaleController {static String getString(int n){return "Cancel";}}
    static class Theme {static class ResourcesProvider {int color=7;}}
    static class Gravity {static final int CENTER_VERTICAL=1, START=2,CENTER=3;}
    static class Color {static final int TRANSPARENT=0,WHITE=0xffffffff;}
    static class TextView {
        boolean selected,checked,focusable; int fill,startPadding,endPadding,compoundPadding,minHeight; RippleDrawable background; String text; java.util.function.Consumer<TextView> click;
        TextView(String s){text=s;}
        void setGravity(int n){}void setMinHeight(int n){minHeight=n;}void setFocusable(boolean b){focusable=b;}void setPaddingRelative(int a,int b,int c,int d){startPadding=a;endPadding=c;}void setPadding(int a,int b,int c,int d){setPaddingRelative(a,b,c,d);}
        void setSelected(boolean b){selected=b;}void setBackground(Drawable d){background=(RippleDrawable)d;fill=background.content.color;}
        void setCompoundDrawablePadding(int n){compoundPadding=n;}void setCompoundDrawablesRelative(Object... d){checked=d[2]!=null;}
        void setOnClickListener(java.util.function.Consumer<TextView> l){click=l;}void tap(){click.accept(this);}
        void keyboardTap(){if(focusable)tap();}
    }
    static class ExpressiveStyle {
        int primary,surface=2,text=3;
        ExpressiveStyle(Theme.ResourcesProvider p){primary=p.color;}
        static int ink(int c){return c;}
        static int mix(int a,int b,float f){return (a+b)/2;}
        static RippleDrawable ripple(GradientDrawable a,int b){return new RippleDrawable(ColorStateList.valueOf((b&0xffffff)|0x23000000),a,null);}
        static GradientDrawable shape(int c,int a,int b){return new GradientDrawable(c,a,b);}
        static TextView label(Context c,String s,int size,int ink,boolean bold){return new TextView(s);}
    }
    static class View{
        interface OnLayoutChangeListener{void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob);}
        final List<OnLayoutChangeListener> listeners=new ArrayList<>();
        int height;float translation;float getTranslationY(){return translation;}void setTranslationY(float v){translation=v;}
        int getHeight(){return height;}int getPaddingTop(){return 0;}int getPaddingBottom(){return 0;}
        void addOnLayoutChangeListener(OnLayoutChangeListener l){listeners.add(l);}
        void layoutHeight(int value){int old=height;height=value;if(old!=value)for(var l:listeners)l.onLayoutChange(this,0,0,280,value,0,0,280,old);}
        void invalidate(){}
    }
    static class ScrollView extends View{
        static boolean initialNested;
        boolean nested=initialNested;int policyChanges;
        boolean isNestedScrollingEnabled(){return nested;}
        void setNestedScrollingEnabled(boolean b){nested=b;policyChanges++;}
    }
    static class MotionEvent{
        static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2;
        final float x,y;final int action;
        MotionEvent(float x,float y){this(ACTION_MOVE,x,y);}MotionEvent(int action,float x,float y){this.action=action;this.x=x;this.y=y;}
        float getX(){return x;}float getY(){return y;}int getActionMasked(){return action;}
    }
    static class ViewCompat{static final int SCROLL_AXIS_VERTICAL=2;}
    static class NestedScrollingParentHelper{void onNestedScrollAccepted(View c,View t,int axes){}void onStopNestedScroll(View t){}}
    static class AndroidUtilities{static float getPixelsInCM(float cm,boolean x){return 160f*cm/2.54f;}}
    static class ParentView{
        public boolean onInterceptTouchEvent(MotionEvent ev){return false;}
        public boolean dispatchTouchEvent(MotionEvent ev){return false;}
    }
    static class ExpressiveActionSheet extends ParentView {
        boolean dismissed;List<TextView> rows=new ArrayList<>(); Runnable cancel;
        final ScrollView scroll=new ScrollView();
        final View containerView=new View(),container=new View(),card=new View();
        final NestedScrollingParentHelper nestedScrollingParentHelper=new NestedScrollingParentHelper();
        View nestedScrollChild;
        boolean canDismissWithSwipe=true,allowNestedScroll=true,disableScroll=false,maybeStartTracking=true,startedTracking=false,
            allowCustomAnimation=true,useFastDismiss;
        int startedTrackingY=0,touchSlop=8;float y;
        ExpressiveActionSheet(Context c,Theme.ResourcesProvider p,CharSequence title){}
        void addContentView(TextView row){rows.add(row);}
        void addCenteredChoice(String label, boolean primary, boolean textOnly, Runnable action){cancel=()->{dismiss();if(action!=null)action.run();};}
        boolean isDismissed(){return dismissed;}void dismiss(){dismissed=true;}
        boolean canDismissWithSwipe(){return canDismissWithSwipe;}boolean canSwipeToBack(MotionEvent ev){return false;}
        void setCanDismissWithSwipe(boolean value){canDismissWithSwipe=value;}
        void requestDisallowInterceptTouchEvent(boolean value){}void onContainerViewTranslation(){}void cancelCurrentAnimation(){}
        POLICY
        NESTED
        INTERCEPT
        boolean processTouchEvent(MotionEvent ev,boolean intercept){
            float dx=Math.abs(ev.getX()),dy=ev.getY()-startedTrackingY;boolean canScrollUp=false;
            CLAIM
            RETURN_GATE
        }
        void checkDismiss(float velX,float velY){
            DISMISS_DECISION
            else containerView.setTranslationY(0);
        }
    }
    CREATE
    static void check(boolean b){if(!b)throw new AssertionError();}
    static void expect(boolean b,String m){if(!b)throw new AssertionError(m);}
    static void verifyScrollPolicy(Context c,Theme.ResourcesProvider p){
        List<Integer> chosen=new ArrayList<>();
        ExpressiveActionSheet sheet=create(c,p,"Motion blur intensity",new String[]{"Soft","Normal","Strong"},1,chosen::add);
        // Existing card has at least 312dp content even without counting the title glyphs.
        int content=40+16;for(TextView v:sheet.rows)content+=v.minHeight+8;
        expect(content>280,"short viewport no longer exercises scrolling");
        expect(sheet.canDismissWithSwipe(),"changed default swipe before any layout");
        sheet.scroll.layoutHeight(280);sheet.card.layoutHeight(content);
        expect(sheet.canDismissWithSwipe(),"layout changed ownership before initial DOWN");
        sheet.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN,0,0));
        // Settled child at scrollY=24; parent must not intercept the first returning MOVE.
        expect(!sheet.onInterceptTouchEvent(new MotionEvent(0,32)),"parent captures overflowing choice sheet return drag");
        expect(sheet.scroll.nested && sheet.onStartNestedScroll(sheet.scroll,sheet.scroll,ViewCompat.SCROLL_AXIS_VERTICAL),
                "choice sheet nested-start policy rejected vertical scroll");
        sheet.onNestedScrollAccepted(sheet.scroll,sheet.scroll,ViewCompat.SCROLL_AXIS_VERTICAL);
        sheet.onNestedScroll(sheet.scroll,0,-24,0,0);
        expect(sheet.containerView.getTranslationY()==0,"consumed child scroll displaced sheet");
        sheet.onStopNestedScroll(sheet.scroll);
        expect(!sheet.dismissed&&chosen.isEmpty(),"consumed drag dismissed or applied choice");
        // A wider/shorter-font layout can fit; switch back to direct swipe without
        // depending on a ScrollView with zero scroll range to emit nested deltas.
        sheet.scroll.layoutHeight(560);sheet.card.layoutHeight(560);
        sheet.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_MOVE,0,16));
        sheet.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_UP,0,16));
        expect(!sheet.canDismissWithSwipe()&&sheet.scroll.nested,"resize switched nested ownership during an existing gesture");
        sheet.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN,0,0));
        expect(sheet.canDismissWithSwipe()&&!sheet.scroll.nested&&!sheet.onStartNestedScroll(sheet.scroll,sheet.scroll,ViewCompat.SCROLL_AXIS_VERTICAL),
                "next DOWN after fitting relayout failed to restore direct swipe");
        sheet.scroll.layoutHeight(280);sheet.card.layoutHeight(content);
        sheet.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_MOVE,0,16));
        expect(sheet.canDismissWithSwipe()&&!sheet.scroll.nested,"overflow changed mode during direct gesture");
        sheet.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_UP,0,16));
        sheet.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN,0,0));
        expect(!sheet.canDismissWithSwipe()&&sheet.scroll.nested,"overflow after resize did not restore child scrolling");
        // Content-only remeasure (font/labels changed), same viewport.
        sheet.card.layoutHeight(280);
        sheet.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_UP,0,0));
        sheet.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN,0,0));
        expect(sheet.canDismissWithSwipe()&&!sheet.scroll.nested,"content-only shrink did not restore direct swipe");
        int before=sheet.scroll.policyChanges;sheet.card.layoutHeight(275);
        sheet.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_UP,0,0));
        sheet.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN,0,0));
        expect(sheet.scroll.policyChanges==before,"same overflow state unnecessarily restarted nested scrolling");
        sheet.card.layoutHeight(content);
        sheet.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_UP,0,0));
        sheet.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN,0,0));
        expect(!sheet.canDismissWithSwipe()&&sheet.scroll.nested,"content-only growth did not restore child scrolling");
        // At the top the child's unconsumed downward drag reaches the actual parent.
        sheet.onNestedScroll(sheet.scroll,0,0,0,-20);sheet.onStopNestedScroll(sheet.scroll);
        expect(!sheet.dismissed&&sheet.containerView.getTranslationY()==0,"small top drag failed to settle");
        sheet.onNestedScrollAccepted(sheet.scroll,sheet.scroll,ViewCompat.SCROLL_AXIS_VERTICAL);
        sheet.onNestedScroll(sheet.scroll,0,0,0,-80);sheet.onStopNestedScroll(sheet.scroll);
        expect(sheet.dismissed&&chosen.isEmpty(),"long top drag no longer dismisses without choice");
        // A non-overflowing ScrollView may emit no nested drag (e.g. API24 when
        // scrollY==0 and it can't scroll further). Preserve both direct ownership and release.
        ExpressiveActionSheet direct=new ExpressiveActionSheet(c,p,"Short");
        expect(direct.onInterceptTouchEvent(new MotionEvent(0,32)),"default direct swipe did not claim");
        direct.onInterceptTouchEvent(new MotionEvent(0,112));direct.checkDismiss(0,0);
        ExpressiveActionSheet shortSheet=create(c,p,"Short",new String[]{"Compact","Large"},0,chosen::add);
        int shortContent=40+16;for(TextView v:shortSheet.rows)shortContent+=v.minHeight+8;
        expect(shortContent<560,"short case unexpectedly exceeds viewport");
        shortSheet.scroll.layoutHeight(560);shortSheet.card.layoutHeight(560);
        shortSheet.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN,0,0));
        expect(shortSheet.canDismissWithSwipe()&&!shortSheet.scroll.nested,"fitting chooser disabled normal swiping");
        expect(shortSheet.onInterceptTouchEvent(new MotionEvent(0,32)),"short chooser lost direct swipe ownership");
        shortSheet.onInterceptTouchEvent(new MotionEvent(0,112));shortSheet.checkDismiss(0,0);
        expect(direct.dismissed&&shortSheet.dismissed&&chosen.isEmpty(),"short sheet no longer dismisses at top");
        ScrollView.initialNested=true;
        var initiallyNested=create(c,p,"Choice",new String[]{"One","Two","Three"},0,chosen::add);
        initiallyNested.scroll.layoutHeight(280);initiallyNested.card.layoutHeight(content);
        initiallyNested.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN,0,0));
        expect(!initiallyNested.canDismissWithSwipe()&&initiallyNested.scroll.nested,"initial native nested flag lost");
        initiallyNested.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_UP,0,0));
        initiallyNested.scroll.layoutHeight(560);initiallyNested.card.layoutHeight(560);
        initiallyNested.dispatchTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN,0,0));
        expect(initiallyNested.canDismissWithSwipe()&&initiallyNested.scroll.nested,"fitting layout did not restore initial native flag");
        ScrollView.initialNested=false;
    }
    public static void main(String[] args) {
        Context c=new Context(); Theme.ResourcesProvider p=new Theme.ResourcesProvider();
        verifyScrollPolicy(c,p);
        for(int theme:new int[]{7,13}){p.color=theme;
        for(int count:new int[]{2,3}) {
            String[] options=new String[count]; Arrays.fill(options,"Option");
            for(int selected=0;selected<count;selected++){
                List<Integer> chosen=new ArrayList<>();
                ExpressiveActionSheet result=create(c,p,"Choice",options,selected,chosen::add);
                check(result.rows.size()>=count && chosen.isEmpty());
                for(int n=0;n<count;n++){
                    TextView row=result.rows.get(n);
                    if(!row.focusable)throw new AssertionError("Appearance choice cannot receive keyboard focus on Android 7");
                    check(row.selected==(n==selected) && !row.checked&&row.minHeight>=48);
                    check(row.startPadding==20 && row.endPadding==20 && row.compoundPadding==0);
                    if(n==selected)check(row.fill==theme);
                    else check(row.fill!=theme);
                }
                check(result.rows.size()==count+1);
                TextView cancel=result.rows.get(count);
                check(cancel.text.equals("Cancel")&&cancel.focusable&&cancel.minHeight==56&&cancel.fill==Color.TRANSPARENT&&cancel.startPadding==12&&cancel.endPadding==12);
                if(cancel.background.mask==null||cancel.background.mask.color!=Color.WHITE)throw new AssertionError("Transparent sheet cancel lacks an opaque ripple mask");
                check(cancel.background.content.color==Color.TRANSPARENT&&cancel.background.content.top==20&&cancel.background.content.bottom==20);
                check(cancel.background.mask.top==20&&cancel.background.mask.bottom==20);
                check(cancel.background.visibleFeedbackAlpha(false,false)==0&&cancel.background.visibleFeedbackAlpha(true,false)==0x23&&cancel.background.visibleFeedbackAlpha(false,true)==0x23);
                check((cancel.background.rippleColor.value&0xffffff)==(theme&0xffffff));
                cancel.keyboardTap();
                result.rows.get(selected).tap();
                check(result.dismissed && chosen.isEmpty());
                for(int i=0;i<count;i++){
                    result=create(c,p,"Choice",options,selected,chosen::add);
                    result.rows.get(i).keyboardTap();
                    check(result.dismissed && chosen.equals(List.of(i)));
                    result.rows.get((i+1)%count).tap();
                    check(chosen.equals(List.of(i)));chosen.clear();
                }
            }
        }}
    }
}
""".replace("CREATE", create).replace("POLICY", policy).replace("NESTED", nested)
        .replace("INTERCEPT", intercept).replace("CLAIM", claim).replace("RETURN_GATE", return_gate)
        .replace("DISMISS_DECISION", dismiss_decision))
    subprocess.run(["java", str(probe)], check=True, timeout=30)

@pytest.mark.skipif(not shutil.which("java"), reason="Java required")
def test_centered_choice_dialog_keyboard_select_and_cancel(tmp_path):
    source = (MAIN / "settingslist/ExpressiveChoiceDialog.java").read_text()
    create = java_block(source, "public static AlertDialog create(")
    probe = tmp_path / "ChoiceDialogProbe.java"
    probe.write_text("""import java.util.*;
import java.util.function.IntConsumer;
class ChoiceDialogProbe {
    static int dp(int d){return d;}
    static class Context {Resources getResources(){return new Resources();}}
    static class Resources {Drawable getDrawable(int id){return new Drawable();}}
    static class Drawable {Drawable mutate(){return this;}void setTint(int c){}void setBounds(int a,int b,int c,int d){}}
    static class ColorStateList {
        final int value; ColorStateList(int value){this.value=value;}
        static ColorStateList valueOf(int value){return new ColorStateList(value);}
    }
    static class GradientDrawable extends Drawable {
        final int color,top,bottom;
        GradientDrawable(int color,int top,int bottom){this.color=color;this.top=top;this.bottom=bottom;}
    }
    static class RippleDrawable extends Drawable {
        final ColorStateList rippleColor; final GradientDrawable content,mask;
        RippleDrawable(ColorStateList color,Drawable content,Drawable mask){
            rippleColor=color;this.content=(GradientDrawable)content;this.mask=(GradientDrawable)mask;
        }
        int visibleFeedbackAlpha(boolean focused,boolean pressed){
            if(!focused&&!pressed)return 0;
            int maskAlpha=(mask==null?content.color:mask.color)>>>24;
            return (rippleColor.value>>>24)*maskAlpha/255;
        }
    }
    static class R {static class drawable {static final int baseline_check_24=1;} static class string {static final int Cancel=2;}}
    static class LocaleController {static String getString(int n){return "Cancel";}}
    static class Theme {static class ResourcesProvider {}}
    static class Gravity {static final int CENTER=3;}
    static class Color {static final int TRANSPARENT=0,WHITE=0xffffffff;}
    static class TextView {
        boolean selected,checked,focusable; int minHeight; CharSequence text; RippleDrawable background;
        java.util.function.Consumer<TextView> click;
        TextView(CharSequence s){text=s;}
        void setGravity(int n){}void setMinHeight(int n){minHeight=n;}void setPadding(int a,int b,int c,int d){}
        void setFocusable(boolean b){focusable=b;}void setSelected(boolean b){selected=b;}
        void setBackground(Drawable d){background=(RippleDrawable)d;}void setCompoundDrawablesRelative(Object... d){checked=d[2]!=null;}
        void setOnClickListener(java.util.function.Consumer<TextView> l){click=l;}
        void tap(){click.accept(this);}
        void keyboardTap(){if(focusable)tap();}
    }
    static class LinearLayout {
        static final int VERTICAL=1;
        List<TextView> rows=new ArrayList<>();
        LinearLayout(Context c){}
        void setOrientation(int n){}void setPadding(int a,int b,int c,int d){}
        void addView(TextView v,Object params){rows.add(v);}
    }
    static class LayoutHelper {static Object createLinear(int... params){return null;}}
    static class ExpressiveStyle {
        int primary=7,surface=2,text=3;
        ExpressiveStyle(Theme.ResourcesProvider p){}
        static int ink(int c){return c;}
        static int mix(int a,int b,float f){return (a+b)/2;}
        static RippleDrawable ripple(GradientDrawable a,int b){return new RippleDrawable(ColorStateList.valueOf((b&0xffffff)|0x23000000),a,null);}
        static GradientDrawable shape(int c,int a,int b){return new GradientDrawable(c,a,b);}
        static TextView label(Context c,CharSequence s,int size,int ink,boolean bold){return new TextView(s);}
    }
    static class AlertDialog {
        boolean showing;LinearLayout content;
        static class Builder {
            AlertDialog dialog=new AlertDialog();
            Builder(Context c,Theme.ResourcesProvider p){}
            Builder setView(LinearLayout v){dialog.content=v;return this;}
            Builder setBlurredBackground(boolean b){return this;}
            AlertDialog create(){return dialog;}
        }
        void setBackgroundColor(int c){}
        boolean isShowing(){return showing;}
        void show(){showing=true;}
        void dismiss(){showing=false;}
    }
    CREATE
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args) {
        Context c=new Context();Theme.ResourcesProvider p=new Theme.ResourcesProvider();
        String[] options={"One","Two","Three"};
        for(int selected=0;selected<options.length;selected++){
            List<Integer> chosen=new ArrayList<>();
            AlertDialog dialog=create(c,p,"Duration",options,selected,chosen::add);
            dialog.show();
            check(dialog.content.rows.size()==options.length+2,"dialog layout changed");
            check(!dialog.content.rows.get(0).focusable,"decorative title became keyboard target");
            for(int i=0;i<options.length;i++){
                TextView row=dialog.content.rows.get(i+1);
                check(row.focusable,"duration choice inaccessible to keyboard on Android 7");
                check(row.selected==(i==selected)&&row.checked==(i==selected)&&row.minHeight>=48,"selection semantics lost");
            }
            TextView cancel=dialog.content.rows.get(options.length+1);
            check(cancel.focusable&&cancel.minHeight>=48,"duration cancel inaccessible to keyboard");
            check(cancel.background.mask!=null&&cancel.background.mask.color==Color.WHITE,"Transparent dialog cancel lacks an opaque ripple mask");
            check(cancel.background.content.color==Color.TRANSPARENT&&cancel.background.content.top==24&&cancel.background.content.bottom==24,"Unfocused dialog cancel background changed");
            check(cancel.background.mask.top==24&&cancel.background.mask.bottom==24,"Dialog mask differs from existing corner radius");
            check(cancel.background.visibleFeedbackAlpha(false,false)==0&&cancel.background.visibleFeedbackAlpha(true,false)==0x23&&cancel.background.visibleFeedbackAlpha(false,true)==0x23,"Dialog focus or press feedback disappears");
            cancel.keyboardTap();dialog.content.rows.get(1).tap();
            check(!dialog.isShowing()&&chosen.isEmpty(),"cancel applied choice");
            for(int i=0;i<options.length;i++){
                dialog=create(c,p,"Duration",options,selected,chosen::add);dialog.show();
                dialog.content.rows.get(i+1).keyboardTap();
                dialog.content.rows.get((i+1)%options.length+1).tap();
                check(!dialog.isShowing()&&chosen.equals(List.of(i)),"keyboard choice failed or applied twice");
                chosen.clear();
            }
        }
    }
}
""".replace("CREATE", create))
    subprocess.run(["java", str(probe)], check=True, timeout=30)
