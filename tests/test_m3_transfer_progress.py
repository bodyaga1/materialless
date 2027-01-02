"""Transfer integration: native MDC bridge parameters and actual progress lifecycle.

Geometry itself belongs to Material's CircularDrawingDelegate and is exercised
separately. This host-side recorder tests the real caller without Android.
"""
from pathlib import Path
import shutil
import subprocess

import pytest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
BASE = JAVA / "app/exteraless/appearance"


@pytest.mark.skipif(not shutil.which("javac") or not shutil.which("java"), reason="host JDK required")
def test_flat_transfer_native_bridge_routing(tmp_path):
    def write(path, source):
        f = tmp_path / path
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(source)
        return f

    files = [write("app/exteraless/appearance/" + name + ".java", (BASE / (name + ".java")).read_text())
             for name in ("M3CircularProgress",)]
    files += [
        write("android/os/SystemClock.java", """package android.os;
            public class SystemClock {public static long now; public static long elapsedRealtime(){return now;}}"""),
        write("android/content/Context.java", "package android.content; public class Context {}"),
        write("android/graphics/Paint.java", """package android.graphics;
            public class Paint {
                public static final int ANTI_ALIAS_FLAG=1;
                public enum Style{STROKE}
                public enum Cap{ROUND,BUTT}
                public enum Join{ROUND,MITER}
                public float width=3f;
                public int color=0xff506070;
                public Paint(int flags){}
                public void setStyle(Style style){}
                public void setStrokeCap(Cap v){} public void setStrokeJoin(Join v){}
                public void setStrokeWidth(float v){width=v;} public float getStrokeWidth(){return width;}
                public void setColor(int c){color=c;} public int getColor(){return color;}
                public void setAlpha(int a){color=(color&0xffffff)|(a<<24);} public int getAlpha(){return color>>>24;}
            }"""),
        write("android/graphics/RectF.java", """package android.graphics;
            public class RectF {
                public float left,top,right,bottom;
                public RectF(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;}
                public float width(){return right-left;} public float height(){return bottom-top;}
                public float centerX(){return (left+right)*.5f;} public float centerY(){return (top+bottom)*.5f;}
                public boolean isEmpty(){return width()<=0||height()<=0;}
            }"""),
        write("android/graphics/Path.java", """package android.graphics;
            public class Path {
                public void rewind(){} public void reset(){} public void moveTo(float x,float y){}
                public void lineTo(float x,float y){} public void close(){}
            }"""),
        write("android/graphics/Canvas.java", """package android.graphics;
            public class Canvas {
                public int arcCalls,nativeCalls,track;
                public float start,sweep,gap;
                public RectF oval; public Paint paint;
                public void drawArc(RectF r,float a,float b,boolean c,Paint p){arcCalls++;start=a;sweep=b;}
                public void drawPath(Path p,Paint paint){}
            }"""),
        write("com/google/android/material/progressindicator/MateriallessCircularIndicator.java", """
            package com.google.android.material.progressindicator;
            import android.content.Context;
            import android.graphics.*;
            public class MateriallessCircularIndicator {
                public MateriallessCircularIndicator(Context context){}
                public void drawArc(Canvas c,RectF r,float start,float sweep,Paint p,int trackColor,float gap){
                    c.nativeCalls++; c.start=start;c.sweep=sweep;
                    c.track=trackColor;c.gap=gap;c.oval=r;c.paint=p;
                }
            }"""),
        write("org/telegram/messenger/AndroidUtilities.java", """package org.telegram.messenger;
            public class AndroidUtilities {public static float density=1f;public static int dp(float x){return (int)Math.ceil(x*density);}}"""),
        write("org/telegram/messenger/ApplicationLoader.java", """package org.telegram.messenger;
            public class ApplicationLoader {public static android.content.Context applicationContext = new android.content.Context();}"""),
        write("org/telegram/messenger/FileLog.java", "package org.telegram.messenger; public class FileLog {public static void e(Throwable t){}}"),
        write("org/telegram/messenger/Utilities.java", """package org.telegram.messenger;
            public class Utilities {public static Q globalQueue=new Q(); public static class Q {public void postRunnable(Runnable r){}}}"""),
        write("app/exteraless/appearance/AppearanceConfig.java", """package app.exteraless.appearance;
            public class AppearanceConfig {public static boolean on=true;public static boolean newLoadingStyle(){return on;}}"""),
        write("app/exteraless/appearance/MaterialMotion.java", """package app.exteraless.appearance;
            public class MaterialMotion {public static boolean on=true;public static boolean enabled(){return on;}}"""),
        write("TransferProbe.java", '''
        import android.graphics.*;
        import android.os.SystemClock;
        import app.exteraless.appearance.*;
        import org.telegram.messenger.AndroidUtilities;
        import org.telegram.messenger.ApplicationLoader;
        public class TransferProbe {
            static final Paint p=new Paint(1);
            static void yes(boolean v,String m){if(!v)throw new AssertionError(m);}
            static void near(float v,float expected,float epsilon,String m){
                yes(Math.abs(v-expected)<epsilon,m+" got="+v+" expected="+expected);
            }
            static Canvas draw(RectF rect,float start,float sweep,long time){
                SystemClock.now=time;
                Canvas c=new Canvas();
                M3CircularProgress.drawTransfer(c,rect,start,sweep,p);
                return c;
            }
            public static void main(String[] args){
                RectF rect=new RectF(3,3,45,45);
                AppearanceConfig.on=false;
                Canvas legacy=draw(rect,30,123,1);
                yes(legacy.arcCalls==1&&legacy.nativeCalls==0&&legacy.start==30&&legacy.sweep==123,"legacy untouched");
                yes(M3CircularProgress.rotateTransfer()&&M3CircularProgress.animateTransfer(),"legacy rotation");
                AppearanceConfig.on=true;
                yes(!M3CircularProgress.rotateTransfer()&&M3CircularProgress.animateTransfer(),"M3 real-progress motion without rotation");
                near(M3CircularProgress.transferInset(p,4),p.width/2,.001f,"stroke inset");

                Canvas a=draw(rect,51,240,350);
                Canvas b=draw(rect,-71,240,700);
                yes(a.start==b.start&&a.sweep==b.sweep&&a.track==b.track,"stationary real progress across frames");
                yes(a.arcCalls==0&&a.nativeCalls==1,"native active segment absent");
                yes(a.oval==rect&&a.paint==p&&p.width==3&&p.color==0xff506070,"caller geometry/paint changed");
                near(a.start,-90,.001f,"12 o'clock"); near(a.sweep,240,.001f,"precise byte progress");
                near(a.gap,4f,.001f,"official track gap");
                yes((a.track>>>24)==38&&(a.track&0xffffff)==(p.color&0xffffff),"track ink");
                Canvas negative=draw(rect,30,-100,200);
                near(negative.start,30,.001f,"negative start");near(negative.sweep,-100,.001f,"negative sweep");

                Canvas full=draw(rect,90,361,600);
                near(full.sweep,360,.001f,"full progress clamped");
                yes(full.track==0,"completion no duplicate track");
                Canvas zero=draw(rect,90,0,50);
                yes(zero.nativeCalls==1&&zero.sweep==0&&zero.track!=0,"zero progress only remaining track");
                yes(draw(rect,90,Float.NaN,50).nativeCalls==0,"invalid progress");
                yes(M3CircularProgress.transferSweep(0f)==0f,"no fake initial progress");
                p.setAlpha(0);
                yes(draw(rect,90,20,50).nativeCalls==0,"invisible indicator");
                p.setAlpha(100);
                Canvas translucent=new Canvas();
                M3CircularProgress.drawTransfer(translucent,rect,-90,200,p,.20f);
                yes((translucent.track>>>24)==20&&(translucent.track&0xffffff)==(p.color&0xffffff),"existing track opacity");
                p.setAlpha(255);
                RectF mini = new RectF(0,0,20,20);
                Canvas small=draw(mini,-90,240,350);
                near(small.gap,2f,.001f,"small icon track gap");
                Canvas unknown=new Canvas();
                SystemClock.now=350;
                M3CircularProgress.drawIndeterminateTransfer(unknown,rect,20,15,p);
                yes(unknown.nativeCalls==1&&unknown.track==0,"unknown path must not draw determinate track");
                near(unknown.start,20,.001f,"unknown spinner moves");

                MaterialMotion.on=false;
                yes(!M3CircularProgress.animateTransfer(),"reduced motion no redraw request");
                Canvas still=draw(rect,12,240,10);
                yes(still.nativeCalls==1&&still.track!=0,"reduced motion native track retained");
                MaterialMotion.on=true;
                AndroidUtilities.density=2.5f;
                RectF dense=new RectF(7.5f,7.5f,112.5f,112.5f);
                Canvas scaled=draw(dense,-90,240,350);
                near(scaled.gap,2.5f*a.gap,.001f,"gap density");
                ApplicationLoader.applicationContext=null;
                Canvas early=draw(rect,30,240,350);
                yes(early.arcCalls==1&&early.nativeCalls==0&&early.sweep==240,"early startup fallback");

                // Generic loading modes retain the previous renderer.
                M3CircularProgress m=new M3CircularProgress();m.setWavy(false);
                Canvas circle=new Canvas();m.draw(circle,rect,15,80,p);
                yes(circle.arcCalls==1&&circle.start==15&&circle.sweep==80&&circle.nativeCalls==0,"generic style unchanged");
            }
        }
        '''),
    ]
    subprocess.run(["javac", "-d", str(tmp_path), *map(str, files)], check=True, timeout=30)
    subprocess.run(["java", "-cp", str(tmp_path), "TransferProbe"], check=True, timeout=30)


def test_transfer_callers_invalidate_only_when_progress_changes_or_spinning():
    media = (JAVA / "org/telegram/ui/Components/MediaActionDrawable.java").read_text()
    radial = (JAVA / "org/telegram/ui/Components/RadialProgress.java").read_text()
    viewer = (JAVA / "org/telegram/ui/PhotoViewer.java").read_text()
    downloads = (JAVA / "org/telegram/ui/bots/BotDownloads.java").read_text()
    shared = (JAVA / "org/telegram/ui/Cells/SharedPhotoVideoCell2.java").read_text()
    assert "boolean animate = M3CircularProgress.animateTransfer()" in media
    assert "if ((M3CircularProgress.rotateTransfer() && animatedDownloadProgress < 1f)" in media
    assert "if (!animate || downloadProgressTime >= 200.0f)" in media
    assert "animated &= M3CircularProgress.animateTransfer();" in media
    assert "if (!AppearanceConfig.newLoadingStyle()" in media
    assert "boolean animate = M3CircularProgress.animateTransfer()" in radial
    assert "if ((animate && (roundRectProgress || M3CircularProgress.rotateTransfer())) || progressDiff > 0) invalidateParent();" in radial
    assert "animated &= M3CircularProgress.animateTransfer();" in radial
    assert "postInvalidate = M3CircularProgress.rotateTransfer() || progressDiff != 0;" in viewer
    assert "animated &= M3CircularProgress.animateTransfer();" in viewer
    assert "unknownStart = animate ?" in downloads and ": -90f;" in downloads
    assert "M3CircularProgress.drawIndeterminateTransfer(canvas, rect, unknownStart" in downloads
    assert "determinateStart = -90f;" in downloads
    assert "(expressive ? 1f - hasPercent : 1f)" in downloads
    assert ".20f * hasPercent" in downloads
    assert "if (animate && (hasPercent < 1f || M3CircularProgress.rotateTransfer())) invalidateSelf();" in downloads
    assert "if (rotate) invalidate();" in shared
    assert "animatedProgress.set(progress, !animate)" in downloads
    assert "NotificationCenter.uploadStoryProgress" in shared and "updateStoryUploadObserver();" in shared
    transfer_source = (BASE / "M3CircularProgress.java").read_text()
    transfer_source = transfer_source[:transfer_source.index("private final Paint trackPaint")]
    assert "M3WaveGeometry" not in transfer_source and "SystemClock.elapsedRealtime()" not in transfer_source
