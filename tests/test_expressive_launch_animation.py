"""Exercise the actual startup renderer with a deterministic clock and a minimal Android host."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"


def test_cold_start_admission_cleanup_and_settings():
    launch = (JAVA / "org/telegram/ui/LaunchActivity.java").read_text()
    entry = java_block(launch, "protected void onPostCreate(")
    assert "pendingStartSplash" in entry and "SPLASH_OFF" in entry
    assert "isClientActivated()" in entry and "MaterialMotion.previewAllowed()" in entry
    allowed = java_block(launch, "private boolean canContinueStartupSplash(")
    for gate in ("matchesAccountSession", "SharedConfig.appLocked", "needShowPasscode()", "ClientAccess.isDenied",
                 "PasscodeHelper.isAccountHidden", "unacceptedTermsOfService", "pendingAppUpdate", "getVisibleDialog()",
                 "startupRoot(", "startupLauncherIntent", "MaterialMotion.previewAllowed()"):
        assert gate in allowed
    root = java_block(launch, "private static boolean startupRoot(")
    assert "instanceof MainTabsActivity" in root and "instanceof DialogsActivity" in root
    launcher = java_block(launch, "private static boolean isStartupLauncherIntent(")
    assert "Intent.CATEGORY_LAUNCHER" in launcher and "Intent.ACTION_MAIN" in launcher
    assert "getData() == null" in launcher and "getClipData() == null" in launcher
    assert "startupLauncherIntent = isStartupLauncherIntent(getIntent())" in launch
    assert "savedInstanceState == null || !startupSplashPresentedInProcess" in launch
    assert "startupSplashPresentedInProcess = true" not in entry
    assert "cloudOrdinaryIntent" not in allowed
    assert "onSystemSplashReleased()" in java_block(launch, "private void syncSystemStartupSplash(")
    assert "systemSplash.remove()" in java_block(launch, "private void syncSystemStartupSplash(")
    ready = java_block(launch, "private boolean startupChatReady(")
    assert "getCurrentVisibleFragment()" in ready and "isLaidOut()" in ready
    assert "dialogsLoaded" in ready and "isLoadingDialogs(0)" in ready
    show = java_block(launch, "private void showStartSplash(")
    expressive, legacy = show.split("// Classic materialless logo", 1)
    assert "ExpressiveLaunchView" in expressive and "START_SPLASH_MIN_MS" not in expressive
    assert "SpinningLogoView" in legacy and "START_SPLASH_MIN_MS" in legacy
    assert "cancelRunOnUIThread" in java_block(launch, "private void dismissStartupSplash(")
    for method in ("protected void onPause(", "protected void onDestroy(", "public void onNewIntent(Intent intent)",
                   "public void showPasscodeActivity(", "private void showUpdateActivity(", "private void showTosActivity("):
        assert "dismissStartupSplash()" in java_block(launch, method)
    settings = (JAVA / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    assert 'link("splashStyle"' in settings and 'link("splashSpeed"' in settings
    assert 'stable.put(offset, "splashStyle")' in settings
    renderer = (JAVA / "app/exteraless/appearance/ExpressiveLaunchView.java").read_text()
    assert "new LoadingIndicator(new ContextThemeWrapper" in renderer
    assert "indicator.getDrawable()" in renderer and "indicatorDrawable.draw(canvas)" in renderer
    assert "indicator.setContainerColor(ColorUtils.setAlphaComponent(accent, 58))" in renderer
    assert "RadialGradient" in renderer and "Math.cos" not in renderer and "drawCircle" not in renderer
    picker = (JAVA / "app/exteraless/appearance/LaunchAnimationPicker.java").read_text()
    assert "new ExpressiveLaunchView(context, provider)" in picker
    assert picker.index("setPositiveButton(") < picker.index("setInt(BuiltInFeatures.SPLASH_STYLE")
    pref = (JAVA / "app/exteraless/features/BuiltInFeatures.java").read_text()
    assert "SPLASH_CLASSIC = 0, SPLASH_EXPRESSIVE = 1, SPLASH_OFF = 2" in pref
    assert "ClassCastException" in java_block(pref, "public static int splashStyle(")


def test_expressive_launch_renderer(tmp_path):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    stubs = {
        "android/content/Context.java": "package android.content; public class Context {}",
        "android/os/Build.java": "package android.os; public class Build { public static class VERSION { public static int SDK_INT=37; }}",
        "android/os/SystemClock.java": "package android.os; public class SystemClock {public static long now; public static long uptimeMillis(){return now;}}",
        "android/graphics/Shader.java": "package android.graphics; public class Shader {public enum TileMode { CLAMP }}",
        "android/graphics/RadialGradient.java": "package android.graphics; public class RadialGradient extends Shader {public RadialGradient(float x,float y,float r,int[] c,float[] s,TileMode m){if(r<=0)throw new AssertionError();}}",
        "android/graphics/Paint.java": "package android.graphics; public class Paint {public static int ANTI_ALIAS_FLAG=1;public Paint(int f){}public void setShader(Shader s){}public void setAlpha(int a){}public void setColor(int c){}}",
        "android/graphics/Canvas.java": """package android.graphics;
public class Canvas {
 public int shapes, layers, glow; public void drawColor(int c){}public void drawRect(float a,float b,float c,float d,Paint p){glow++;}
 public int saveLayerAlpha(float a,float b,float c,float d,int alpha){if(alpha<0||alpha>255)throw new AssertionError();layers++;return 1;}public void restoreToCount(int x){}
}""",
        "android/graphics/drawable/Drawable.java": """package android.graphics.drawable;
public class Drawable {
 public interface Callback {} public Callback callback;
 public int l,t,r,b; public void setBounds(int l,int t,int r,int b){this.l=l;this.t=t;this.r=r;this.b=b;}
 public void setCallback(Callback c){callback=c;}
}""",
        "android/view/ContextThemeWrapper.java": "package android.view;import android.content.Context;public class ContextThemeWrapper extends Context{public ContextThemeWrapper(Context c,int theme){}}",
        "android/view/View.java": """package android.view;
import android.content.Context;import android.graphics.Canvas;import android.graphics.drawable.Drawable;import java.util.ArrayList;
public class View implements Drawable.Callback {public static final int IMPORTANT_FOR_ACCESSIBILITY_NO=2,VISIBLE=0;boolean clickable;public int frames;
 public ArrayList<Runnable> posted=new ArrayList<>(); public View(Context c){} public void setImportantForAccessibility(int i){}public void setClickable(boolean v){clickable=v;}public boolean isClickable(){return clickable;}
 public int getWidth(){return 400;}public int getHeight(){return 800;} public boolean isShown(){return true;} public int getWindowVisibility(){return VISIBLE;}
 public void post(Runnable r){posted.add(r);}public void invalidate(){}public void postInvalidateOnAnimation(){frames++;}
 protected void onSizeChanged(int w,int h,int ow,int oh){}protected void onDraw(Canvas c){}protected void onWindowVisibilityChanged(int v){}
 protected void onAttachedToWindow(){}protected void onDetachedFromWindow(){}protected void onVisibilityChanged(View v,int x){}protected boolean verifyDrawable(Drawable d){return false;}
}""",
        "com/google/android/material/R.java": "package com.google.android.material; public class R {public static class style {public static int Theme_Material3_DayNight_NoActionBar=1;}}",
        "com/google/android/material/loadingindicator/LoadingIndicator.java": """package com.google.android.material.loadingindicator;
import android.content.Context;
public class LoadingIndicator {
 public static LoadingIndicator last; public int size,width,height,color,containerColor=1;
 public LoadingIndicatorDrawable drawable=new LoadingIndicatorDrawable(); public LoadingIndicator(Context c){last=this;}
 public void setIndicatorSize(int n){size=n;}public void setContainerWidth(int n){width=n;}public void setContainerHeight(int n){height=n;}
 public void setIndicatorColor(int... c){color=c[0];}public void setContainerColor(int c){containerColor=c;}
 public LoadingIndicatorDrawable getDrawable(){return drawable;}
}""",
        "com/google/android/material/loadingindicator/LoadingIndicatorDrawable.java": """package com.google.android.material.loadingindicator;
import android.graphics.drawable.Drawable;import android.graphics.Canvas;
public class LoadingIndicatorDrawable extends Drawable {
 public boolean visible,animating; public int starts;
 public boolean setVisible(boolean visible,boolean restart,boolean animate){this.visible=visible;animating=visible&&animate;if(animating)starts++;return true;}
 public void draw(Canvas c){if(visible)c.shapes++;}
}""",
        "androidx/core/graphics/ColorUtils.java": "package androidx.core.graphics; public class ColorUtils {public static double calculateLuminance(int c){return .2;}public static double calculateContrast(int a,int b){return 4;}public static int blendARGB(int a,int b,float f){return a;}public static int setAlphaComponent(int c,int a){return (c&0xffffff)|(a<<24);}}",
        "org/telegram/messenger/AndroidUtilities.java": "package org.telegram.messenger;public class AndroidUtilities {public static int dp(float p){return Math.round(p);}public static float getAnimatorDurationScale(){return 1;}}",
        "org/telegram/ui/ActionBar/Theme.java": "package org.telegram.ui.ActionBar; public class Theme {public static int key_windowBackgroundWhite=1,key_featuredStickers_addButton=2,key_windowBackgroundWhiteBlackText=3;public interface ResourcesProvider{}public static int getColor(int i,ResourcesProvider p){return 0xff224466;}}",
        "app/exteraless/appearance/MaterialMotion.java": "package app.exteraless.appearance; public class MaterialMotion {public static boolean motion=true;public static boolean enabled(){return motion;}public static boolean previewAllowed(){return motion;}}",
        "app/exteraless/appearance/LaunchHarness.java": """package app.exteraless.appearance;
import android.content.Context;import android.graphics.Canvas;import android.os.SystemClock;
import com.google.android.material.loadingindicator.LoadingIndicator;
import com.google.android.material.loadingindicator.LoadingIndicatorDrawable;
public class LaunchHarness {
 static boolean safe=true,ready; static int finished;
 static void expect(boolean v){if(!v)throw new AssertionError();}
 static LoadingIndicatorDrawable drawable(){return LoadingIndicator.last.drawable;}
 static ExpressiveLaunchView start(int duration){SystemClock.now=0;finished=0;safe=true;ready=false;MaterialMotion.motion=true;ExpressiveLaunchView v=new ExpressiveLaunchView(new Context(),null,()->safe,()->ready,()->finished++,duration);v.onSizeChanged(400,800,0,0);v.onAttachedToWindow();return v;}
 static Canvas draw(ExpressiveLaunchView v,long time){SystemClock.now=time;Canvas canvas=new Canvas();v.onDraw(canvas);if(!v.posted.isEmpty()){for(Runnable r:v.posted)r.run();v.posted.clear();}return canvas;}
 public static void main(String[] args){
  ExpressiveLaunchView v=start(260);ready=true;
  expect(LoadingIndicator.last.size==37 && LoadingIndicator.last.width==54 && LoadingIndicator.last.height==54);
  expect((LoadingIndicator.last.containerColor >>> 24)==58 && (LoadingIndicator.last.containerColor&0xffffff)==(LoadingIndicator.last.color&0xffffff));
  expect(drawable().l==173 && drawable().t==373 && drawable().r==227 && drawable().b==427);
  expect(drawable().callback==v && v.verifyDrawable(drawable()));
  Canvas first=draw(v,0);expect(first.shapes==1 && first.glow==1 && drawable().animating && drawable().starts==1);expect(finished==0);
  expect(draw(v,16).shapes==1);expect(draw(v,1299).layers==0);expect(finished==0 && drawable().starts==1);
  expect(draw(v,1300).shapes==1);expect(draw(v,1400).layers==1);expect(finished==0);
  expect(draw(v,1560).shapes==0 && finished==1 && !drawable().animating);draw(v,1700);expect(finished==1 && !v.isClickable());
  v.onDetachedFromWindow();expect(drawable().callback==null&&!drawable().visible);
  v=start(260);ready=true;v.awaitSystemSplash();draw(v,0);draw(v,380);expect(draw(v,1200).layers==0&&!drawable().animating);
  expect(finished==0);v.onSystemSplashReleased();
  expect(draw(v,1201).shapes==1 && drawable().starts==1);expect(draw(v,2500).layers==0);expect(draw(v,2501).shapes==1);
  expect(draw(v,2600).layers==1);expect(draw(v,2761).shapes==0 && finished==1);
  v=start(260);ready=true;v.awaitSystemSplash();draw(v,0);expect(draw(v,1399).layers==0&&!drawable().animating);draw(v,1400);
  expect(draw(v,1500).layers==1 && drawable().animating);expect(draw(v,1660).shapes==0 && finished==1);
  v=start(180);expect(draw(v,0).shapes==1);expect(draw(v,1399).shapes==1);expect(draw(v,1400).layers==0);expect(draw(v,1480).layers==1);draw(v,1580);expect(finished==1);
  v=start(260);draw(v,0);safe=false;expect(draw(v,16).shapes==0 && finished==1 && !drawable().animating);
  v=start(260);MaterialMotion.motion=false;expect(draw(v,0).shapes==0 && finished==1 && v.frames==0);
  v=new ExpressiveLaunchView(new Context(),null);v.onSizeChanged(300,120,0,0);v.onAttachedToWindow();
  expect(LoadingIndicator.last.size==22&&LoadingIndicator.last.width==32&&LoadingIndicator.last.height==32);
  v.onSizeChanged(1200,800,300,120);expect(LoadingIndicator.last.size==41&&LoadingIndicator.last.width==60);
  v.onSizeChanged(300,120,1200,800);
  expect(draw(v,0).shapes==1 && !v.isClickable() && v.frames==0 && !drawable().animating);
  MaterialMotion.motion=true;for(int t=0;t<2000;t+=17)expect(draw(v,t).shapes==1);expect(v.posted.isEmpty()&&drawable().starts==1);
  v.onWindowVisibilityChanged(8);expect(!drawable().animating&&!drawable().visible);
  v.onWindowVisibilityChanged(0);draw(v,2010);expect(drawable().animating);
  v.onVisibilityChanged(v,8);expect(!drawable().animating);v.onDetachedFromWindow();expect(drawable().callback==null);
 }
}""",
    }
    files = []
    for name, value in stubs.items():
        path = tmp_path / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(value)
        files.append(str(path))
    subprocess.run(["javac", "-d", str(tmp_path), *files, str(JAVA / "app/exteraless/appearance/ExpressiveLaunchView.java")], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "app.exteraless.appearance.LaunchHarness"], check=True)


def test_launcher_intent_and_selected_mode_admission(tmp_path):
    """Compile real admission/default methods, not a separately reimplemented policy."""
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    launch = (JAVA / "org/telegram/ui/LaunchActivity.java").read_text()
    pref = (JAVA / "app/exteraless/features/BuiltInFeatures.java").read_text()
    entry = java_block(launch, "private static boolean isStartupLauncherIntent(")
    root = java_block(launch, "private static boolean startupRoot(")
    style = java_block(pref, "public static int splashStyle(")
    harness = """
public class GateHarness {
    static class Intent {
        static final String ACTION_MAIN="MAIN", CATEGORY_LAUNCHER="LAUNCHER";
        String action=ACTION_MAIN; boolean category, extras, data, clip;
        String getAction(){return action;}
        Object getData(){return data?new Object():null;}
        Object getClipData(){return clip?new Object():null;}
        boolean hasCategory(String value){return category;}
        java.util.List<Integer> getExtras(){return extras?java.util.List.of(1):null;}
    }
    static class BaseFragment {}
    static class MainTabsActivity extends BaseFragment {}
    static class DialogsActivity extends BaseFragment {}
    static class LoginActivity extends BaseFragment {}
    static final String SPLASH_STYLE="splash_style";
    static final int SPLASH_CLASSIC=0,SPLASH_EXPRESSIVE=1,SPLASH_OFF=2;
    static Object stored;
    static int integer(String key,int fallback){return stored==null?fallback:(Integer)stored;}
    static void expect(boolean v){if(!v)throw new AssertionError();}
""" + entry + root + style + """
    public static void main(String[] args) {
        Intent i=new Intent();
        expect(isStartupLauncherIntent(i));
        i.extras=true;expect(!isStartupLauncherIntent(i));
        i.category=true;expect(isStartupLauncherIntent(i)); // OEM launcher extras
        i.data=true;expect(!isStartupLauncherIntent(i));
        i.data=false;i.clip=true;expect(!isStartupLauncherIntent(i));
        i.clip=false;i.action="VIEW";expect(!isStartupLauncherIntent(i));
        expect(!isStartupLauncherIntent(null));
        expect(startupRoot(new MainTabsActivity()));expect(startupRoot(new DialogsActivity()));
        expect(!startupRoot(new LoginActivity()));expect(!startupRoot(null));
        expect(splashStyle()==SPLASH_CLASSIC);
        stored=1;expect(splashStyle()==SPLASH_EXPRESSIVE);
        stored=2;expect(splashStyle()==SPLASH_OFF);
        stored=99;expect(splashStyle()==SPLASH_CLASSIC);
        stored="malformed";expect(splashStyle()==SPLASH_CLASSIC);
    }
}
"""
    src = tmp_path / "GateHarness.java"
    src.write_text(harness)
    subprocess.run(["javac", "-d", str(tmp_path), str(src)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "GateHarness"], check=True)
