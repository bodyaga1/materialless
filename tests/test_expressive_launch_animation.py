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
    assert "isClientActivated()" in entry and "MaterialMotion.enabled()" in entry
    allowed = java_block(launch, "private boolean canContinueStartupSplash(")
    for gate in ("matchesAccountSession", "SharedConfig.appLocked", "needShowPasscode()", "ClientAccess.isDenied",
                 "PasscodeHelper.isAccountHidden", "unacceptedTermsOfService", "pendingAppUpdate", "getVisibleDialog()",
                 "instanceof MainTabsActivity", "cloudOrdinaryIntent"):
        assert gate in allowed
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
        "android/graphics/Path.java": """package android.graphics;
public class Path {
 public int count; public void rewind(){count=0;}public void moveTo(float x,float y){check(x,y);}public void lineTo(float x,float y){check(x,y);}public void close(){}
 private void check(float x,float y){if(!Float.isFinite(x)||!Float.isFinite(y))throw new AssertionError();count++;}
}""",
        "android/graphics/Canvas.java": """package android.graphics;
public class Canvas {
 public int shapes, layers; public void drawColor(int c){}public void drawRect(float a,float b,float c,float d,Paint p){}public void drawCircle(float x,float y,float r,Paint p){}
 public void drawPath(Path p,Paint paint){if(p.count!=72)throw new AssertionError();shapes++;}public int saveLayerAlpha(float a,float b,float c,float d,int alpha){if(alpha<0||alpha>255)throw new AssertionError();layers++;return 1;}public void restoreToCount(int x){}
}""",
        "android/view/View.java": """package android.view;
import android.content.Context;import android.graphics.Canvas;import java.util.ArrayList;
public class View {public static final int IMPORTANT_FOR_ACCESSIBILITY_NO=2,VISIBLE=0;boolean clickable;public int frames;
 public ArrayList<Runnable> posted=new ArrayList<>(); public View(Context c){} public void setImportantForAccessibility(int i){}public void setClickable(boolean v){clickable=v;}public boolean isClickable(){return clickable;}
 public int getWidth(){return 400;}public int getHeight(){return 800;} public boolean isShown(){return true;} public int getWindowVisibility(){return VISIBLE;}
 public void post(Runnable r){posted.add(r);}public void invalidate(){}public void postInvalidateOnAnimation(){frames++;}
 protected void onSizeChanged(int w,int h,int ow,int oh){}protected void onDraw(Canvas c){}protected void onWindowVisibilityChanged(int v){} }""",
        "androidx/core/graphics/ColorUtils.java": "package androidx.core.graphics; public class ColorUtils {public static double calculateLuminance(int c){return .2;}public static double calculateContrast(int a,int b){return 4;}public static int blendARGB(int a,int b,float f){return a;}public static int setAlphaComponent(int c,int a){return c;}}",
        "org/telegram/messenger/AndroidUtilities.java": "package org.telegram.messenger;public class AndroidUtilities {public static int dp(float p){return Math.round(p);}public static float getAnimatorDurationScale(){return 1;}}",
        "org/telegram/ui/ActionBar/Theme.java": "package org.telegram.ui.ActionBar; public class Theme {public static int key_windowBackgroundWhite=1,key_featuredStickers_addButton=2,key_windowBackgroundWhiteBlackText=3;public interface ResourcesProvider{}public static int getColor(int i,ResourcesProvider p){return 0xff224466;}}",
        "app/exteraless/appearance/MaterialMotion.java": "package app.exteraless.appearance; public class MaterialMotion {public static boolean motion=true;public static boolean enabled(){return motion;}public static boolean previewAllowed(){return motion;}}",
        "app/exteraless/appearance/LaunchHarness.java": """package app.exteraless.appearance;
import android.content.Context;import android.graphics.Canvas;import android.os.SystemClock;
public class LaunchHarness {
 static boolean safe=true,ready; static int finished;
 static void expect(boolean v){if(!v)throw new AssertionError();}
 static ExpressiveLaunchView start(int duration){SystemClock.now=0;finished=0;safe=true;ready=false;MaterialMotion.motion=true;ExpressiveLaunchView v=new ExpressiveLaunchView(new Context(),null,()->safe,()->ready,()->finished++,duration);v.onSizeChanged(400,800,0,0);return v;}
 static Canvas draw(ExpressiveLaunchView v,long time){SystemClock.now=time;Canvas canvas=new Canvas();v.onDraw(canvas);if(!v.posted.isEmpty()){for(Runnable r:v.posted)r.run();v.posted.clear();}return canvas;}
 public static void main(String[] args){
  ExpressiveLaunchView v=start(260);ready=true;
  expect(draw(v,0).shapes==1);expect(finished==0);
  expect(draw(v,16).shapes==1);expect(draw(v,100).layers==1);expect(finished==0);
  expect(draw(v,276).shapes==0 && finished==1);draw(v,400);expect(finished==1 && !v.isClickable());
  v=start(180);expect(draw(v,0).shapes==1);expect(draw(v,900).shapes==1);expect(draw(v,1400).layers==0);expect(draw(v,1480).layers==1);draw(v,1580);expect(finished==1);
  v=start(260);draw(v,0);safe=false;expect(draw(v,16).shapes==0 && finished==1);
  v=start(260);MaterialMotion.motion=false;expect(draw(v,0).shapes==0 && finished==1 && v.frames==0);
  v=new ExpressiveLaunchView(new Context(),null);v.onSizeChanged(400,800,0,0);expect(draw(v,0).shapes==1 && !v.isClickable() && v.frames==0);
  MaterialMotion.motion=true;for(int t=0;t<2000;t+=17)expect(draw(v,t).shapes==1);expect(v.posted.isEmpty());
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
