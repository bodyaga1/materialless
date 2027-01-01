"""Run the actual preview timeline and selection with deterministic synthetic animator frames.

This local host model tests logical selections, position targets and in-bounds synthetic
coordinates, not native spring rendering or real touch delivery.
"""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

CHAT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/chats"


def test_automatic_swipe_preview_visits_each_action_once_with_optional_wrap(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    preview = (CHAT / "MessageSwipePreview.java").read_text()
    helper = (CHAT / "MessageSwipeActionsHelper.java").read_text()
    begin = java_block(preview, "private void begin()")
    center = next(line.strip() for line in preview.splitlines() if "private float center()" in line)
    start = helper[helper.index("        float above = centerY - parent.getPaddingTop();"):
                   helper.index("        colors = new ExpressiveStyle(provider);", helper.index("public void start("))]
    constants = helper[helper.index("    public static final int TRIGGER_DP"):
                       helper.index("    private final View parent;")]
    # Use the actual fixed preview height; movement beyond it is not a real gesture.
    assert "addView(demo, ExpressiveStyle.row(LayoutParams.MATCH_PARENT, dp(172)" in preview
    methods = "\n".join(java_block(helper, signature) for signature in (
        "public void update(float offset, float x, float y, boolean feedback)",
        "public MessageSwipeAction selected(float releasedOffset)",
    ))
    if "boolean advanceDemoStep()" in helper:
        methods += "\n" + java_block(helper, "boolean advanceDemoStep()")
    fixture = r'''
import java.util.*;

class SwipePreviewTimelineProbe {
    static float density=1f;
    static int dp(float v){return (int)Math.ceil(v*density);}
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    interface Callback {void frame(ValueAnimator a);}
    static class Animator{}
    static class AnimatorListenerAdapter {public void onAnimationEnd(Animator a){}}
    static class ValueAnimator extends Animator {
        Callback callback;long duration;float value;AnimatorListenerAdapter listener;
        static int fps=60,starts;static boolean skip,onlyFinal;
        static ValueAnimator ofFloat(float a,float b){return new ValueAnimator();}
        void setDuration(long d){duration=d;}
        void setInterpolator(Object interpolator){}
        void addUpdateListener(Callback cb){callback=cb;}
        void addListener(AnimatorListenerAdapter l){listener=l;}
        Object getAnimatedValue(){return value;}
        void send(float value){this.value=value;callback.frame(this);}
        void start(){
            starts++;
            if(onlyFinal){send(1f);}
            else if(skip){send(0f);send(.11f);send(.91f);send(1f);}
            else {
                for(int i=0;i<Math.ceil(duration*fps/1000f);i++)send(Math.min(1f,(i*1000f/fps)/duration));
                send(1f);
            }
            listener.onAnimationEnd(this);
        }
    }
    static class MaterialMotion {static boolean enabled=true;static boolean enabled(){return enabled;}}
    static class NekoConfig {static final NekoConfig disableVibration=new NekoConfig();boolean Bool(){return false;}}
    static class HapticFeedbackConstants {static final int CLOCK_TICK=1,KEYBOARD_TAP=2;}
    enum MessageSwipeAction {
        A,B,C,D,E,F,G,H,I;
        final int titleRes=ordinal();
    }
    final ArrayList<MessageSwipeAction> actions=new ArrayList<>();
    final ArrayList<Integer> shown=new ArrayList<>();
    final boolean loop,reversed;
    final Helper helper=new Helper(this);
    ValueAnimator animator;float slide;
    final int width;
    int getHeight(){return dp(172);}int getWidth(){return dp(width);}
    int getPaddingTop(){return 0;}int getPaddingBottom(){return 0;}
    boolean isAttachedToWindow(){return true;}
    void invalidate(){}
    boolean performHapticFeedback(int code){throw new AssertionError("automatic preview vibrated");}
    SwipePreviewTimelineProbe(int count,boolean loop,boolean reversed,int width){
        for(int i=0;i<count;i++)actions.add(MessageSwipeAction.values()[i]);
        this.loop=loop;this.reversed=reversed;this.width=width;
    }
    void cancel(){helper.clear();slide=0;}
    void offset(float v){slide=v;}
    MessageSwipeAction displayedSelection;
    static class R{static class string{static final int OEChatsSwipePreviewSelected=0;}}
    static String getString(int id){return Integer.toString(id);}
    static class LocaleController{static String formatString(int id,String value){return value;}}
    final Status status=new Status();
    class Status {void setText(String value){shown.add(Integer.parseInt(value));}}
    // SELECT
    // CENTER
    // BEGIN
    // PLAY
    // CONSTANTS
    // SELECTION
    static class Helper {
        final SwipePreviewTimelineProbe parent;final Selection selection=new Selection();
        final ArrayList<MessageSwipeAction> actions=new ArrayList<>();
        final Object positionSpring=new Object(),visibilitySpring=new Object(),fillSpring=new Object(),ringSpring=new Object(),
            position=new Object(), visibility=new Object(), fill=new Object(), ring=new Object();
        final ArrayList<Integer> aimedSlots=new ArrayList<>();
        boolean beyondMax,seenReverse;
        float minY=Float.MAX_VALUE,maxY=-Float.MAX_VALUE,minX=Float.MAX_VALUE,maxX=-Float.MAX_VALUE;
        Helper(SwipePreviewTimelineProbe parent){this.parent=parent;}
        void start(List<MessageSwipeAction> available,boolean loop,boolean reverse,float centerY){
            clear();actions.addAll(available);
            // START
            seenReverse=selection.reverse;
        }
        void aim(Object spring,Object holder,float target){if(spring==positionSpring&&target>0)aimedSlots.add(Math.round(target/SPRING));}
        void reset(Object spring,Object holder,float target){aim(spring,holder,target);}
        void clear(){actions.clear();selection.start(0,false,false,1,dp(TRIGGER_DP),dp(FIRST_STEP),dp(STEP));}
        void record(float x,float y){minY=Math.min(minY,y);maxY=Math.max(maxY,y);minX=Math.min(minX,x);maxX=Math.max(maxX,x);}
        // METHODS
    }
    public static void main(String[] args){
        int cases=0;
        for(float d:new float[]{1f,1.5f,2.625f,3f})for(int fps:new int[]{30,60,90,120})
            for(boolean skip:new boolean[]{false,true})for(int count=1;count<=9;count++)
            for(boolean loop:new boolean[]{false,true})for(boolean reverse:new boolean[]{false,true}){
                density=d;ValueAnimator.fps=fps;ValueAnimator.skip=skip;
                MaterialMotion.enabled=true;
                SwipePreviewTimelineProbe p=new SwipePreviewTimelineProbe(count,loop,reverse,280);
                p.play();
                ArrayList<Integer> expected=new ArrayList<>(),targets=new ArrayList<>();
                for(int i=0;i<count;i++)expected.add(i);
                if(loop&&count>1)expected.add(0);
                for(int i=1;i<expected.size();i++)targets.add(i);
                String name="fps="+fps+" density="+d+" count="+count+" loop="+loop+" reverse="+reverse+" skip="+skip;
                check(expected.equals(p.shown),"incorrect displayed order "+name+" expected="+expected+" actual="+p.shown);
                check(targets.equals(p.helper.aimedSlots),"position targets "+name+" expected="+targets+" actual="+p.helper.aimedSlots);
                check(p.helper.minX>=0&&p.helper.maxX<=p.getWidth()&&p.helper.minY>=0&&p.helper.maxY<=p.getHeight(),
                    "synthetic input outside preview "+name+" X="+p.helper.minX+".."+p.helper.maxX+" Y="+p.helper.minY+".."+p.helper.maxY);
                check(p.helper.seenReverse==reverse,"reverse lost "+name);
                check(p.displayedSelection.ordinal()==expected.get(expected.size()-1)&&p.slide==0f&&p.animator==null,
                    "final displayed action or settled preview incorrect "+name);
                cases++;
            }
        for(boolean reverse:new boolean[]{false,true})for(boolean loop:new boolean[]{false,true}){
            MaterialMotion.enabled=false;density=1f;
            SwipePreviewTimelineProbe p=new SwipePreviewTimelineProbe(5,loop,reverse,280);int before=ValueAnimator.starts;
            p.play();
            check(p.shown.equals(List.of(0))&&p.slide==-72f&&ValueAnimator.starts==before&&p.animator==null,
                "reduced motion should show the first real choice statically");
            check(p.helper.seenReverse==reverse&&p.helper.aimedSlots.isEmpty(),"reduced-motion slot or direction changed");
        }
        MaterialMotion.enabled=true;
        ValueAnimator.onlyFinal=true;density=1f;
        SwipePreviewTimelineProbe narrow=new SwipePreviewTimelineProbe(9,true,true,48);
        narrow.play();
        check(narrow.shown.equals(List.of(0,1,2,3,4,5,6,7,8,0))&&narrow.helper.minX>=0
                &&narrow.helper.maxX<=narrow.getWidth()&&narrow.helper.minY>=0&&narrow.helper.maxY<=narrow.getHeight(),
                "last-only frame must settle correct status using bounded coordinates");
        SwipePreviewTimelineProbe p=new SwipePreviewTimelineProbe(0,true,false,280);int before=ValueAnimator.starts;
        p.play();check(ValueAnimator.starts==before&&p.shown.isEmpty(),"empty preview started");
        System.out.println(cases+" automatic timelines plus reduced-motion/empty cases passed");
    }
}
'''
    # The update body is the original source with observation of fixture-local input only.
    methods = methods.replace("int previous = selection.slot;", "record(x,y);\n        int previous = selection.slot;", 1)
    for marker, code in (
        ("SELECT", java_block(preview, "private void select(MessageSwipeAction action)")),
        ("CENTER", center), ("BEGIN", begin), ("PLAY", java_block(preview, "void play()")),
        ("CONSTANTS", constants), ("SELECTION", java_block(helper, "static final class Selection")),
        ("START", start), ("METHODS", methods),
    ):
        fixture = fixture.replace("// " + marker + "\n", code + "\n")
    target = tmp_path / "SwipePreviewTimelineProbe.java"
    target.write_text(fixture)
    interpolator = tmp_path / "android/view/animation/LinearInterpolator.java"
    interpolator.parent.mkdir(parents=True)
    interpolator.write_text("package android.view.animation; public class LinearInterpolator {}")
    subprocess.run([javac, "-d", str(tmp_path), str(target), str(interpolator)], check=True, timeout=30)
    result = subprocess.run([java, "-cp", str(tmp_path), "SwipePreviewTimelineProbe"], text=True,
                            capture_output=True, timeout=30)
    assert result.returncode == 0, result.stdout + result.stderr
