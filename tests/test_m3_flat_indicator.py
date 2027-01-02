"""Contract checks for the native MDC flat circular renderer.

The app delegates its actual path to MDC 1.14.0; these host checks exercise
adapter direction, progress, track, shader preservation and endpoint routing.
"""
from pathlib import Path
import shutil
import subprocess

import pytest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'
BRIDGE = JAVA / 'com/google/android/material/progressindicator/MateriallessCircularIndicator.java'


def test_native_mdc_delegate_is_flat_and_uses_actual_progress():
    code = BRIDGE.read_text()
    assert "implementation 'com.google.android.material:material:1.14.0'" in (ROOT / 'TMessagesProj/build.gradle').read_text()
    assert 'R.style.Widget_Material3Expressive_CircularProgressIndicator)' in code
    assert 'CircularProgressIndicator_Wavy' not in code
    assert 'new CircularDrawingDelegate(spec)' in code
    assert 'delegate.fillIndicator(canvas, piecePaint, active, 255)' in code
    assert 'delegate.fillTrack(canvas, piecePaint, active.endFraction, active.startFraction + 1f,' in code
    assert 'active.endFraction = active.startFraction + Math.abs(sweep) / 360f;' in code
    assert 'spec.waveAmplitude = 0;' in code and 'spec.waveSpeed = 0;' in code
    assert 'active.amplitudeFraction = 0f;' in code and 'active.phaseFraction = 0f;' in code
    assert 'if (sweep == 0f)' in code and 'if (Math.abs(sweep) == 360f)' in code
    assert 'INDICATOR_DIRECTION_COUNTERCLOCKWISE' in code
    assert 'shader.setLocalMatrix(hadShaderMatrix ? originalShader : null)' in code
    assert 'canvas.restoreToCount(save)' in code
    assert 'Math.sin' not in code and 'lineTo' not in code


@pytest.mark.skipif(not shutil.which('javac') or not shutil.which('java'), reason='host JDK required')
def test_adapter_native_calls_and_paint_state(tmp_path):
    def write(path, source):
        f = tmp_path / path
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(source)
        return f

    files = [
        write('android/content/Context.java', 'package android.content; public class Context {}'),
        write('android/view/ContextThemeWrapper.java', 'package android.view; public class ContextThemeWrapper extends android.content.Context { public ContextThemeWrapper(android.content.Context c,int s){} }'),
        write('com/google/android/material/R.java', 'package com.google.android.material; public class R { public static class style {public static int Theme_Material3_DayNight_NoActionBar,Widget_Material3Expressive_CircularProgressIndicator;} }'),
        write('android/graphics/Rect.java', 'package android.graphics; public class Rect {public int left,top,right,bottom;public void set(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;}}'),
        write('android/graphics/RectF.java', '''package android.graphics;
            public class RectF{public final float l,t,r,b;public RectF(float l,float t,float r,float b){this.l=l;this.t=t;this.r=r;this.b=b;}
             public float width(){return r-l;}public float height(){return b-t;}public float centerX(){return (l+r)/2;}public float centerY(){return (t+b)/2;}}'''),
        write('android/graphics/Matrix.java', '''package android.graphics;
            public class Matrix {public int tag;public void reset(){tag=0;}public void setValues(float[] m){tag=7;}
             public boolean invert(Matrix out){out.tag=8;return true;}public void setConcat(Matrix a,Matrix b){tag=9;}}'''),
        write('android/graphics/Shader.java', '''package android.graphics;
            public class Shader {public int tag=42;public boolean getLocalMatrix(Matrix out){out.tag=tag;return tag!=0;}
             public void setLocalMatrix(Matrix in){tag=in==null?0:in.tag;}}'''),
        write('android/graphics/Paint.java', '''package android.graphics;
            public class Paint {public static final int ANTI_ALIAS_FLAG=1;public enum Style{STROKE,FILL}public enum Cap{ROUND,BUTT}public enum Join{ROUND,MITER}
             int color=0xff000000;float width=4;Style style=Style.FILL;Cap cap=Cap.BUTT;Join join=Join.MITER;Shader shader;
             public Paint(int f){}public void set(Paint o){color=o.color;width=o.width;style=o.style;cap=o.cap;join=o.join;shader=o.shader;}
             public int getColor(){return color;}public void setColor(int c){color=c;}public int getAlpha(){return color>>>24;}
             public void setStrokeWidth(float w){width=w;}public float getStrokeWidth(){return width;}public void setStyle(Style v){style=v;}
             public void setStrokeCap(Cap v){cap=v;}public void setStrokeJoin(Join v){join=v;}public Cap getStrokeCap(){return cap;}
             public Shader getShader(){return shader;}public void setShader(Shader s){shader=s;}}'''),
        write('android/graphics/Canvas.java', '''package android.graphics;
            public class Canvas {public int circles,active,track,depth,direction,color;public float start,end,trackStart,trackEnd,centerX,centerY,radius;public int gap;
             public int save(){return ++depth;}public void restoreToCount(int n){depth=n-1;}
             public void translate(float x,float y){}public void scale(float x,float y){}
             public void drawCircle(float x,float y,float r,Paint p){circles++;centerX=x;centerY=y;radius=r;color=p.getColor();}}'''),
        write('com/google/android/material/progressindicator/CircularProgressIndicator.java', '''package com.google.android.material.progressindicator;
            public class CircularProgressIndicator {public static final int INDICATOR_DIRECTION_CLOCKWISE=0,INDICATOR_DIRECTION_COUNTERCLOCKWISE=1;}'''),
        write('com/google/android/material/progressindicator/CircularProgressIndicatorSpec.java', '''package com.google.android.material.progressindicator;
            public class CircularProgressIndicatorSpec {public int indicatorInset,indicatorTrackGapSize,waveAmplitude,waveSpeed,wavelengthDeterminate,wavelengthIndeterminate,trackThickness,indicatorSize,indicatorDirection;
             public boolean useRelativeTrackCornerRadius;public float trackCornerRadiusFraction;
             public CircularProgressIndicatorSpec(android.content.Context c,Object attrs,int a,int s){} }'''),
        write('com/google/android/material/progressindicator/DrawingDelegate.java', '''package com.google.android.material.progressindicator;
            class DrawingDelegate {static class ActiveIndicator {float startFraction,endFraction,amplitudeFraction,phaseFraction,rotationDegree;int color,gapSize;boolean isDeterminate;}}'''),
        write('com/google/android/material/progressindicator/CircularDrawingDelegate.java', '''package com.google.android.material.progressindicator;
            import android.graphics.*;
            class CircularDrawingDelegate {private final CircularProgressIndicatorSpec s;CircularDrawingDelegate(CircularProgressIndicatorSpec s){this.s=s;}
             void validateSpecAndAdjustCanvas(Canvas c,Rect bounds,float f,boolean a,boolean b){if(s.waveAmplitude!=0||s.waveSpeed!=0)throw new AssertionError("not flat"); c.direction=s.indicatorDirection;}
             void fillIndicator(Canvas c,Paint p,DrawingDelegate.ActiveIndicator a,int alpha){if(a.amplitudeFraction!=0||a.phaseFraction!=0||alpha!=255)throw new AssertionError("phase/alpha");c.active++;c.start=a.startFraction;c.end=a.endFraction;c.color=a.color;}
             void fillTrack(Canvas c,Paint p,float a,float b,int color,int alpha,int gap){c.track++;c.trackStart=a;c.trackEnd=b;c.gap=gap;}}'''),
        write('AdapterProbe.java', '''
            import android.graphics.*;import com.google.android.material.progressindicator.*;
            public class AdapterProbe {
                static void ck(boolean b){if(!b)throw new AssertionError();}
                static void near(float v,float e){ck(Math.abs(v-e)<.0001f);}
                public static void main(String[] args){
                    var m=new MateriallessCircularIndicator(new android.content.Context());
                    var r=new RectF(10,20,50,60);var p=new Paint(1);p.setColor(0x99556677);p.setStrokeWidth(4);var shader=new Shader();p.setShader(shader);
                    Canvas c=new Canvas();m.drawArc(c,r,-90,90,p,0x23556677,4);
                    ck(c.active==1&&c.track==1&&c.direction==0&&c.gap==4&&c.depth==0&&c.color==0x99556677);
                    near(c.start,0);near(c.end,.25f);near(c.trackStart,.25f);near(c.trackEnd,1f);
                    ck(p.getColor()==0x99556677&&p.getStrokeWidth()==4&&p.getStrokeCap()==Paint.Cap.BUTT&&shader.tag==42);
                    Canvas n=new Canvas();m.drawArc(n,r,-90,-180,p);ck(n.direction==1&&n.active==1&&n.track==0);near(n.end,.5f);
                    Canvas tiny=new Canvas();m.drawArc(tiny,r,-90,1.8f,p,0x23556677,4);ck(tiny.active==1&&tiny.track==1&&tiny.gap==2);
                    Canvas z=new Canvas();m.drawArc(z,r,-90,0,p,0x23556677,4);ck(z.circles==1&&z.active==0&&z.color==0x23556677);near(z.centerX,30);near(z.centerY,40);near(z.radius,20);
                    Canvas f=new Canvas();m.drawArc(f,r,-90,360,p,0x23556677,4);ck(f.circles==1&&f.active==0&&f.track==0&&f.color==0x99556677);
                    ck(shader.tag==42&&p.getStrokeCap()==Paint.Cap.BUTT);
                }
            }'''),
    ]
    files.append(write('com/google/android/material/progressindicator/MateriallessCircularIndicator.java', BRIDGE.read_text()))
    subprocess.run(['javac', '-d', str(tmp_path), *map(str, files)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'AdapterProbe'], check=True)
