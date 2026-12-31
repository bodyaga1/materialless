"""Regression for the real local-name input sheet and both native/legacy IME paths."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
SETTINGS = ROOT / "app/exteraless/settingslist"


def test_local_name_entry_enables_only_scoped_ime_motion_after_entrance():
    profile = (ROOT / "org/telegram/ui/ProfileActivity.java").read_text()
    alias = java_block(profile, "private void setUserAlias()")
    expressive = alias[alias.index("if (BuiltInFeatures.expressiveSettings())"):alias.index("AlertDialog.Builder builder")]
    assert "getString(R.string.SetLocalName), true" in expressive
    assert "editText.setFocusable(false)" in expressive
    assert "sheet.synchronizeInputWithKeyboard(" in expressive
    assert expressive.index("sheet.synchronizeInputWithKeyboard(") < expressive.index("editText.setFocusableInTouchMode(true)")
    assert "AndroidUtilities.showKeyboard(editText)" in expressive
    assert "editText.postDelayed" not in expressive
    assert "valid.getAsBoolean()" in expressive
    assert "sheet.addConfirmationButtons" in expressive
    assert "save.run()" in expressive
    sheet = (SETTINGS / "ExpressiveActionSheet.java").read_text()
    entrance = java_block(sheet, "private void onInputEntranceFinished()")
    assert entrance.index("inputImeMotion.opened()") < entrance.index("ready.run()")
    assert "onInputReady = null;" in entrance
    assert "onInputEntranceFinished();" in java_block(sheet, "public void onOpenAnimationEnd()")
    assert "if (showInputWithoutAnimation) onInputEntranceFinished();" in java_block(sheet, "public void show()")
    assert "showInputWithoutAnimation = value;" in java_block(sheet, "public void setShowWithoutAnimation(boolean value)")
    assert "inputImeMotion == null ? dp(16) + getSystemBottomInset()" in sheet
    inset = java_block(sheet, "private int contentBottomInset()")
    assert "getInsetsIgnoringVisibility(android.view.WindowInsets.Type.navigationBars())" in inset
    assert sheet.count("new InputSheetImeMotion(") == 1


@pytest.fixture
def motion_probe(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    stubs = {
        "android/os/Build.java": """package android.os; public class Build {public static class VERSION {public static int SDK_INT=37;}}""",
        "androidx/annotation/NonNull.java": "package androidx.annotation; public @interface NonNull {}",
        "androidx/annotation/RequiresApi.java": "package androidx.annotation; public @interface RequiresApi {int value();}",
        "android/animation/Animator.java": "package android.animation; public class Animator {}",
        "android/animation/AnimatorListenerAdapter.java": """package android.animation;
        public class AnimatorListenerAdapter {public void onAnimationEnd(Animator a) {}}""",
        "android/animation/ValueAnimator.java": """package android.animation;
        import java.util.*;
        public class ValueAnimator extends Animator {
            public static ValueAnimator latest;
            float from,to,value;
            List<AnimatorListenerAdapter> ends=new ArrayList<>();
            public interface Update {void onAnimationUpdate(ValueAnimator a);}
            List<Update> updates=new ArrayList<>();
            public static ValueAnimator ofFloat(float... v){
              ValueAnimator a=new ValueAnimator(); a.from=v[0]; a.to=v[v.length-1]; a.value=a.from; latest=a; return a;
            }
            public void setDuration(long value){}
            public void setInterpolator(Object value){}
            public void addUpdateListener(Update x){updates.add(x);}
            public void addListener(AnimatorListenerAdapter x){ends.add(x);}
            public Object getAnimatedValue(){return value;}
            public void start(){advance(0);}
            public void advance(float f){value=from+(to-from)*f; for(Update u:updates)u.onAnimationUpdate(this);}
            public void cancel(){for(AnimatorListenerAdapter l:ends) l.onAnimationEnd(this);}
            public void finish(){advance(1);cancel();}
        }""",
        "org/telegram/ui/ActionBar/AdjustPanLayoutHelper.java": """package org.telegram.ui.ActionBar;
        public class AdjustPanLayoutHelper { public static long keyboardDuration=250; public static Object keyboardInterpolator=new Object(); }""",
        "android/view/WindowInsets.java": """package android.view; public class WindowInsets { public static class Type {
            public static int ime(){return 8;}}}""",
        "android/view/WindowInsetsAnimation.java": """package android.view;
        import java.util.*;
        public class WindowInsetsAnimation {
            private final int type; public float fraction;
            public WindowInsetsAnimation(int type){this.type=type;}
            public int getTypeMask(){return type;}
            public float getInterpolatedFraction(){return fraction;}
            public static class Bounds {}
            public static abstract class Callback {
                public static final int DISPATCH_MODE_CONTINUE_ON_SUBTREE=1;
                public Callback(int mode){}
                public void onPrepare(WindowInsetsAnimation a){}
                public Bounds onStart(WindowInsetsAnimation a,Bounds b){return b;}
                public abstract WindowInsets onProgress(WindowInsets i,List<WindowInsetsAnimation> a);
                public void onEnd(WindowInsetsAnimation a){}
            }
        }""",
        "android/view/View.java": """package android.view;
        import java.util.*;
        public class View {
            public int top;
            public float translation;
            public boolean attached=true;
            public WindowInsetsAnimation.Callback callback;
            public List<OnLayoutChangeListener> layout=new ArrayList<>();
            public List<OnAttachStateChangeListener> attach=new ArrayList<>();
            public List<Runnable> posted=new ArrayList<>();
            public interface OnLayoutChangeListener {
                void onLayoutChange(View v,int l,int t,int r,int b,int oldL,int oldT,int oldR,int oldB);}
            public interface OnAttachStateChangeListener {
                void onViewAttachedToWindow(View v); void onViewDetachedFromWindow(View v);}
            public void addOnLayoutChangeListener(OnLayoutChangeListener listener){layout.add(listener);}
            public void addOnAttachStateChangeListener(OnAttachStateChangeListener listener){attach.add(listener);}
            public void setWindowInsetsAnimationCallback(WindowInsetsAnimation.Callback v){callback=v;}
            public boolean isAttachedToWindow(){return attached;}
            public int getTop(){return top;}
            public float getTranslationY(){return translation;}
            public void setTranslationY(float y){translation=y;}
            public float visibleTop(){return top+translation;}
            public void postOnAnimation(Runnable task){posted.add(task);}
            public void invalidate(){}
            public void relayout(int now){int old=top;top=now;for(OnLayoutChangeListener listener:layout)
                listener.onLayoutChange(this,0,now,1,now+100,0,old,1,old+100);}
            public void flush(){for(Runnable task:new ArrayList<>(posted))task.run();posted.clear();}
            public void detach(){attached=false;for(OnAttachStateChangeListener listener:attach)listener.onViewDetachedFromWindow(this);}
        }""",
    }
    probe = """
package app.exteraless.settingslist;
import android.view.*;
import android.animation.ValueAnimator;
import android.os.Build;
import java.util.*;

public class ImeMotionProbe {
    static void same(float actual,float expected){if(Math.abs(actual-expected)>0.01f)throw new AssertionError(actual+" != "+expected);}
    static void check(boolean b){if(!b)throw new AssertionError();}
    final View root=new View(), sheet=new View();
    boolean alive=true, visible=false;
    InputSheetImeMotion motion;
    ImeMotionProbe(int api) {
        Build.VERSION.SDK_INT=api;
        sheet.top=780;
        motion=new InputSheetImeMotion(root,sheet,()->alive,()->visible);
    }
    void frame(WindowInsetsAnimation a,float fraction) {
        a.fraction=fraction;
        root.callback.onProgress(new WindowInsets(),List.of(a));
    }
    void begin(WindowInsetsAnimation a,boolean keyboard,int top) {
        root.callback.onPrepare(a);
        visible=keyboard;
        sheet.relayout(top);
        root.callback.onStart(a,new WindowInsetsAnimation.Bounds());
    }
    void nativeMotion() {
        WindowInsetsAnimation nonIme=new WindowInsetsAnimation(1);
        root.callback.onPrepare(nonIme);
        check(!motion.moving()); // no navigation-only animation capture
        WindowInsetsAnimation first=new WindowInsetsAnimation(8);
        sheet.setTranslationY(25);
        begin(first,true,600);
        frame(first,.5f);
        same(sheet.getTranslationY(),25); // don't fight the entrance
        root.callback.onEnd(first);
        sheet.top=780; sheet.translation=0; visible=false; motion.opened();
        WindowInsetsAnimation show=new WindowInsetsAnimation(8), hide=new WindowInsetsAnimation(8);
        begin(show,true,380);
        same(sheet.visibleTop(),780);
        frame(show,.25f);same(sheet.visibleTop(),680);
        frame(show,.5f);same(sheet.visibleTop(),580);
        begin(hide,false,780);
        same(sheet.visibleTop(),580); // reverse while still moving
        root.callback.onEnd(show); // stale end must not reset new translation
        frame(hide,.5f);same(sheet.visibleTop(),680);
        root.callback.onEnd(hide);
        // Reopening before the queued end cleanup must preserve the frame.
        WindowInsetsAnimation reopen=new WindowInsetsAnimation(8);
        begin(reopen,true,380);sheet.flush();
        same(sheet.visibleTop(),680);
        frame(reopen,.5f);same(sheet.visibleTop(),530);
        frame(reopen,1f);same(sheet.visibleTop(),380);
        root.callback.onEnd(reopen);sheet.flush();
        same(sheet.translation,0);check(!motion.moving());
        WindowInsetsAnimation closing=new WindowInsetsAnimation(8);
        begin(closing,false,780);frame(closing,.3f);
        alive=false; sheet.translation=94;
        frame(closing,1);root.callback.onEnd(closing);sheet.flush();
        same(sheet.translation,94); // dismissal's animation now owns translation
        root.detach();check(root.callback==null);
    }
    void legacyMotion() {
        check(root.callback==null);
        motion.opened();
        sheet.relayout(760);same(sheet.translation,0); // non-keyboard layout
        visible=true;sheet.relayout(400);
        same(sheet.visibleTop(),760);
        ValueAnimator first=ValueAnimator.latest;
        first.advance(.5f);same(sheet.visibleTop(),580);
        visible=false;sheet.relayout(760);
        same(sheet.visibleTop(),580); // cancel cannot snap to former target
        ValueAnimator second=ValueAnimator.latest;
        first.cancel();same(sheet.visibleTop(),580);
        second.advance(.5f);same(sheet.visibleTop(),670);
        second.finish();same(sheet.translation,0);check(!motion.moving());
        visible=true;sheet.relayout(420);
        ValueAnimator third=ValueAnimator.latest;
        root.detach();sheet.translation=100;third.finish();
        same(sheet.translation,100);check(!motion.moving());
    }
    public static void main(String[] args) {
        new ImeMotionProbe(37).nativeMotion();new ImeMotionProbe(28).legacyMotion();
        // Native API devices may still have an IME with no callback: use legacy fallback.
        ImeMotionProbe p=new ImeMotionProbe(37);p.motion.opened();p.visible=true;p.sheet.relayout(420);
        same(p.sheet.visibleTop(),780);ValueAnimator.latest.finish();same(p.sheet.visibleTop(),420);
    }
}
"""
    files = []
    for path, contents in {**stubs, "ImeMotionProbe.java": probe}.items():
        target = tmp_path / path
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(contents)
        files.append(str(target))
    subprocess.run([javac, "-d", str(tmp_path), str(SETTINGS / "InputSheetImeMotion.java"), *files], check=True, timeout=30)
    return java, tmp_path


def test_native_and_legacy_keyboard_frames_remain_continuous(motion_probe):
    java, tmp_path = motion_probe
    subprocess.run([java, "-cp", str(tmp_path), "app.exteraless.settingslist.ImeMotionProbe"], check=True, timeout=20)
