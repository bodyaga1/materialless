"""Run the production reflection renderer on a JVM Canvas recorder."""
from pathlib import Path
import subprocess
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "TMessagesProj/src/main/java/app/exteraless/badges"


def test_reflection_attached_to_actual_mesh_then_engraving():
    view = (BASE / "SupporterSealView.java").read_text()
    face = java_block(view, "private void drawFace(Canvas canvas, boolean front)")
    assert face.index("canvas.drawBitmap(face, matrix, paint)") < face.index(
        "reflection.draw(canvas, matrix, geometry, front, ambientPhase)") < face.index(
        "canvas.drawPath(engraving, paint)")
    assert "new SealReflection(bitmap, kind)" in view
    assert "new SealReflection(backside, kind)" in view
    assert "if (Math.abs(facing) > .003f)" in view
    ambient = java_block(view, "private void updateAmbient()")
    assert "ambientVisible()" in ambient and "ambientPhase" in ambient
    assert "LiteMode.FLAG_PARTICLES" in ambient
    assert "MaterialMotion.enabled()" in java_block(view, "private boolean ambientVisible()")
    shader = (BASE / "SealReflection.java").read_text()
    draw = java_block(shader, "void draw(Canvas canvas, Matrix projection")
    assert "new " not in draw and "canvas.concat(projection)" in draw
    assert "new ComposeShader(light, silhouette, PorterDuff.Mode.DST_IN)" in shader


def test_production_shader_draw_and_geometry_all_materials(tmp_path):
    android = tmp_path / "android/graphics"
    android.mkdir(parents=True)
    stubs = {
        "Bitmap": "public int getWidth(){return 512;} public int getHeight(){return 512;}",
        "Matrix": """
            public float sx, sy, angle, tx, ty;
            public void setScale(float x,float y){sx=x;sy=y;}
            public void postRotate(float a){angle=a;}
            public void postTranslate(float x,float y){tx=x;ty=y;}
        """,
        "Shader": """
            public enum TileMode { CLAMP }
            public Matrix local;
            public void setLocalMatrix(Matrix m){local=m;}
        """,
        "BitmapShader": "public BitmapShader(Bitmap b,TileMode x,TileMode y){}",
        "LinearGradient": """
            public int[] colors; public float[] stops;
            public LinearGradient(float a,float b,float c,float d,int[] colors,float[] stops,TileMode t){
                this.colors=colors;this.stops=stops;
            }
        """,
        "PorterDuff": "public enum Mode { DST_IN }",
        "ComposeShader": """
            public Shader light, mask;
            public ComposeShader(Shader a,Shader b,PorterDuff.Mode mode){light=a;mask=b;}
        """,
        "Paint": """
            public static final int ANTI_ALIAS_FLAG=1,FILTER_BITMAP_FLAG=2;
            public Shader shader; public int alpha;
            public Paint(int flags){}
            public void setShader(Shader s){shader=s;}
            public void setAlpha(int a){alpha=a;}
        """,
        "Canvas": """
            public int depth,draws;
            public Matrix projection; public Paint paint;
            public void save(){depth++;}
            public void concat(Matrix m){projection=m;}
            public void drawRect(float l,float t,float r,float b,Paint p){
                if(l!=0||t!=0||r!=512||b!=512||depth!=1)throw new AssertionError();
                paint=p;draws++;
            }
            public void restore(){depth--;}
        """,
    }
    for name, body in stubs.items():
        parent = " extends Shader" if name in ("BitmapShader", "LinearGradient", "ComposeShader") else ""
        (android / (name + ".java")).write_text(
            "package android.graphics; public class " + name + parent + "{" + body + "}")
    probe = tmp_path / "ReflectionProbe.java"
    probe.write_text(r'''
package app.exteraless.badges;
import android.graphics.*;
import java.util.*;
class SupporterBadge {
    enum Kind {SUPPORTER,TREE,ORBIT,PIONEER,GUITAR_YUI,GUITAR_MIO,GUITAR_AZUSA,
        SUPPORTER_SILVER,SUPPORTER_GOLD,SUPPORTER_DIAMOND}
}
public class ReflectionProbe {
    static void require(boolean valid){if(!valid)throw new AssertionError();}
    public static void main(String[] args) {
        SupporterSealGeometry g=new SupporterSealGeometry();
        Matrix projection=new Matrix();
        for(SupporterBadge.Kind k: SupporterBadge.Kind.values()){
            SealReflection r=new SealReflection(new Bitmap(),k);
            Set<Integer> strengths=new HashSet<>();
            Set<Integer> positions=new HashSet<>();
            for(int yaw=-180;yaw<=180;yaw+=15)
              for(int pitch=-180;pitch<=180;pitch+=30){
                g.rotate(yaw,pitch);
                boolean front=g.frontFacing()>0;
                Canvas canvas=new Canvas();
                r.draw(canvas,projection,g,front,.37f);
                require(canvas.depth==0&&canvas.draws==1&&canvas.projection==projection);
                require(canvas.paint.alpha>=0&&canvas.paint.alpha<=255);
                var composed=(ComposeShader)canvas.paint.shader;
                require(composed.mask instanceof BitmapShader);
                var gradient=(LinearGradient)composed.light;
                var m=gradient.local;
                require(m.sx>0&&m.sy>0&&Float.isFinite(m.angle)&&Float.isFinite(m.tx));
                require((gradient.colors[0]>>>24)==0&&(gradient.colors[7]>>>24)==0);
                require((gradient.colors[4]>>>24)<=120);
                strengths.add(canvas.paint.alpha);positions.add(Math.round(m.tx));
              }
            require(strengths.size()>8&&positions.size()>8);
            g.rotate(0,0);
            Canvas start=new Canvas();
            r.draw(start,projection,g,true,0f);
            var shader=(ComposeShader)start.paint.shader;
            var gradient=(LinearGradient)shader.light;
            float x=gradient.local.tx;
            r.draw(start,projection,g,true,.25f);
            require(Math.abs(gradient.local.tx-x)>80);
            r.draw(start,projection,g,true,1f);
            require(Math.abs(gradient.local.tx-x)<.01f);
            require(start.paint.shader==shader);
        }
    }
}
''')
    subprocess.run(["javac", "-d", str(tmp_path), *map(str, android.glob("*.java")),
                    str(BASE / "SupporterSealGeometry.java"), str(BASE / "SealReflection.java"), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "app.exteraless.badges.ReflectionProbe"], check=True)
