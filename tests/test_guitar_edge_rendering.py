"""Exercise the production guitar/tier smooth-edge renderer at actual turn angles.

The host Canvas adapter checks the shared mesh submitted by onDraw; Android
GPU rasterization and touch/animation timing require a device or emulator.
"""
from pathlib import Path
import subprocess
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "TMessagesProj/src/main/java/app/exteraless/badges"


def test_scene_projection_and_draw_dispatch(tmp_path):
    source = (BASE / "SupporterSealView.java").read_text()
    draw = java_block(source, "protected void onDraw(Canvas canvas)")
    helpers = "".join(java_block(source, signature) for signature in (
        "private void drawGuitarFaceUnderlay(Canvas canvas, boolean front)",
        "private int guitarEdgeColor(int ring)",
        "private int mixShade(int base, float light)",
    ))
    tier_depth = source.split("private static final float[] TIER_Z = ", 1)[1].split(";",1)[0]
    probe = tmp_path / "GuitarRenderProbe.java"
    probe.write_text(r'''
package app.exteraless.badges;

class ProbeView {
    protected void onDraw(GuitarRenderProbe.Canvas c) {}
    int getWidth() {return 280;}
    int getHeight() {return 280;}
}
public class GuitarRenderProbe extends ProbeView {
    enum Kind {ORBIT, TREE, GUITAR_YUI, GUITAR_MIO, GUITAR_AZUSA, SUPPORTER, PIONEER, SUPPORTER_SILVER, SUPPORTER_GOLD, SUPPORTER_DIAMOND}
    static class SupporterBadge {static class Kind {
        static final GuitarRenderProbe.Kind TREE=GuitarRenderProbe.Kind.TREE, ORBIT=GuitarRenderProbe.Kind.ORBIT;
    }}
    static class Build {static class VERSION {static int SDK_INT=37;}}
    static class Paint {
        enum Style {FILL, FILL_AND_STROKE}
        int color; Style style;
        void setColor(int c){color=c;}
        void setStyle(Style s){style=s;}
        void setStrokeWidth(float v){}
    }
    static class Color {
        static final int WHITE=0xffffffff;
        static int rgb(int r,int g,int b){return 0xff000000|(r<<16)|(g<<8)|b;}
        static int red(int c){return (c>>>16)&255;}
        static int green(int c){return (c>>>8)&255;}
        static int blue(int c){return c&255;}
    }
    static class ColorUtils {
        static int blendARGB(int a,int b,float f){
            return Color.rgb((Color.red(a)+Color.red(b))/2,(Color.green(a)+Color.green(b))/2,(Color.blue(a)+Color.blue(b))/2);
        }
    }
    static class Path {
        void rewind(){}
        void moveTo(float x,float y){require(Float.isFinite(x)&&Float.isFinite(y),"path move");}
        void lineTo(float x,float y){require(Float.isFinite(x)&&Float.isFinite(y),"path line");}
        void close(){}
    }
    static class Canvas {
        enum VertexMode {TRIANGLES}
        int vertexDraws,pathDraws; final int n;
        Canvas(int n){this.n=n;}
        boolean isHardwareAccelerated(){return true;}
        void save(){}
        void restore(){}
        void translate(float x,float y){}
        void scale(float x,float y){}
        void drawPath(Path p,Paint paint){pathDraws++;}
        void drawVertices(VertexMode mode,int count,float[] v,int vo,float[] t,int to,int[] colors,int co,short[] indices,int io,int indexCount,Paint paint){
            vertexDraws++;
            require(mode==VertexMode.TRIANGLES && count==4*n*2,"shared vertex array");
            require(indexCount>0 && indexCount%6==0 && indexCount<=18*n,"valid index count");
            require(paint.style==Paint.Style.FILL,"no stroked side seams");
            for(float coordinate:v) require(Float.isFinite(coordinate),"projection finite");
            for(int color:colors) require((color>>>24)==255,"opaque interpolated material");
            for(int i=0;i<indexCount;i+=6){
                int a=indices[i],b=indices[i+1],c=indices[i+2],d=indices[i+5];
                require(a==indices[i+3] && c==indices[i+4],"shared diagonal");
                require(b==a+n && c==d+n && d%n==(a+1)%n,"adjacent shared vertices");
                require(a>=0 && c<4*n && d>=0,"indices in bounds");
            }
        }
    }
    static final int RINGS=4;
    static final float[] RADIUS={1f,1.018f,1.018f,1f};
    final Kind kind;
    final boolean guitar;
    final boolean smoothEdge=true;
    final float[] outline,meshDepth;
    static final float[] TIER_Z = ''' + tier_depth + r''';
    final GuitarEdgeGeometry guitarEdge;
    final int N;
    final float[][] rings;
    final float[] guitarVertices,depth;
    final int[] guitarColors,shade,sideOrder;
    final short[] guitarTriangles;
    final SupporterSealGeometry geometry=new SupporterSealGeometry();
    final Paint paint=new Paint();
    final Path path=new Path(),orbitFar=new Path(),orbitNear=new Path();
    final Object bitmap=new Object();
    static class ClaudeFrames { void draw(Canvas c,float y,float p,float e){throw new AssertionError("guitar used Claude renderer");} void drawStatic(Canvas c,float e){throw new AssertionError("guitar used Claude renderer");} }
    static class ClaudeModel { boolean hasFailed(){return false;} boolean isReady(){return true;} void pose(float y,float p){} }
    final ClaudeModel claudeModel=null;
    final ClaudeFrames claudeFrames=null;
    // The production constructor enables this renderer only for model
    // collectibles. Guitar/tier fixtures must not dispatch into that branch.
    static class CollectibleModelFrames {
        boolean hasManualPose(){throw new AssertionError("guitar queried collectible model pose");}
        void draw(Canvas c,float y,float e,boolean idle,boolean visible){throw new AssertionError("guitar used collectible model renderer");}
    }
    static class ValueAnimator { boolean isRunning(){return false;} }
    final CollectibleModelFrames collectibleFrames=null;
    final ValueAnimator motion=null;
    final Object velocity=null;
    boolean dragging,returnPending,modelManualGesture;
    boolean ambientVisible(){return true;}
    final boolean celebration=false, thumbnailOnly=false;
    float yaw,pitch;
    int faces;
    GuitarRenderProbe(Kind kind,float[] outline){
        this.kind=kind;
        guitar=kind==Kind.GUITAR_YUI||kind==Kind.GUITAR_MIO||kind==Kind.GUITAR_AZUSA;
        meshDepth=guitar?GuitarEdgeGeometry.Z:TIER_Z;
        this.outline=outline;N=outline.length/2;guitarEdge=new GuitarEdgeGeometry(outline);
        rings=new float[RINGS][3*N];guitarVertices=new float[RINGS*2*N];guitarColors=new int[RINGS*N];
        guitarTriangles=new short[18*N];depth=new float[3*N];shade=new int[3*N];sideOrder=new int[3*N];
    }
    void maybeScheduleIdleTurn(){}
    void updateAmbient(){}
    void drawSnowflakes(Canvas c,float e){}
    void drawCelebration(Canvas c,float e){}
    void drawParticles(Canvas c){}
    void drawThumbnail(Canvas c,float e){throw new AssertionError("guitar used static thumbnail");}
    void buildOrbit(){}
    void drawOrbit(Canvas c,Path p,boolean b){}
    void drawFace(Canvas c,boolean front){faces++;require(front==(geometry.frontFacing()>0),"face orientation");}
    static void require(boolean value,String why){if(!value)throw new AssertionError(why);}
''' + draw + helpers + r'''
    static float cross(float ax,float ay,float bx,float by,float cx,float cy) {
        return (bx-ax)*(cy-ay)-(by-ay)*(cx-ax);
    }
    void verifyGeometry(){
        for(int i=0;i<N;i++){
            // Both planar textures share the exact same 2D boundary.
            require(guitarEdge.x(0,i)==outline[2*i] && guitarEdge.y(0,i)==outline[2*i+1],"front aligns");
            require(guitarEdge.x(3,i)==outline[2*i] && guitarEdge.y(3,i)==outline[2*i+1],"back aligns");
            float dx=guitarEdge.x(1,i)-outline[2*i],dy=guitarEdge.y(1,i)-outline[2*i+1];
            require(Math.abs(Math.hypot(dx,dy)-.005)<.00001,"constant bevel thickness");
            require(guitarEdge.x(1,i)==guitarEdge.x(2,i)&&guitarEdge.y(1,i)==guitarEdge.y(2,i),"straight wall");
            int j=(i+1)%N;
            require(dx*(outline[2*j+1]-outline[2*i+1])-dy*(outline[2*j]-outline[2*i])>-.00002,"outward offset");
            // No crossing at narrow tuner/headstock concavities.
            for(int k=i+2;k<N;k++){
                if(i==0 && k==N-1)continue;
                int l=(k+1)%N;
                float ax=guitarEdge.x(1,i),ay=guitarEdge.y(1,i),bx=guitarEdge.x(1,j),by=guitarEdge.y(1,j);
                float cx=guitarEdge.x(1,k),cy=guitarEdge.y(1,k),dx2=guitarEdge.x(1,l),dy2=guitarEdge.y(1,l);
                require(!(cross(ax,ay,bx,by,cx,cy)*cross(ax,ay,bx,by,dx2,dy2)<-1e-12 &&
                        cross(cx,cy,dx2,dy2,ax,ay)*cross(cx,cy,dx2,dy2,bx,by)<-1e-12),"bevel self-intersection");
            }
        }
    }
    void run(){
        verifyGeometry();
        Build.VERSION.SDK_INT=37;
        for(int y=-180;y<=180;y+=15) for(int p=-75;p<=75;p+=15){
            yaw=y;pitch=p;faces=0;
            Canvas canvas=new Canvas(N);onDraw(canvas);
            require(canvas.vertexDraws==1,"one depth-sorted side mesh");
            require(canvas.pathDraws==faces,"only the continuous face underlay");
            require(faces==(Math.abs(geometry.frontFacing())>.003f?1:0),"correct edge-on face culling");
            for(int ring=0;ring<4;ring++) for(int i=0;i<N;i++){
                float light=guitarEdge.light(geometry,ring,i);
                require(Float.isFinite(light)&&light>=.28f&&light<=1f,"smooth lighting finite");
            }
        }
        // Older hardware Canvas cannot use native drawVertices; it uses the
        // same smoothed contour/normal data in the bounded path fallback.
        Build.VERSION.SDK_INT=28;
        yaw=65;pitch=16;faces=0;
        Canvas old=new Canvas(N);onDraw(old);
        require(old.vertexDraws==0&&old.pathDraws>4&&faces==1,"legacy fallback");
    }
    public static void main(String[] args){
        new GuitarRenderProbe(Kind.GUITAR_YUI,CollectibleGuitarOutline.YUI).run();
        new GuitarRenderProbe(Kind.GUITAR_MIO,CollectibleGuitarOutline.MIO).run();
        new GuitarRenderProbe(Kind.GUITAR_AZUSA,CollectibleGuitarOutline.AZUSA).run();
        new GuitarRenderProbe(Kind.SUPPORTER_SILVER,SupporterSealGeometry.OUTLINE).run();
        new GuitarRenderProbe(Kind.SUPPORTER_GOLD,SupporterSealGeometry.OUTLINE).run();
        new GuitarRenderProbe(Kind.SUPPORTER_DIAMOND,SupporterSealGeometry.OUTLINE).run();
    }
}
''')
    subprocess.run(["javac", "-d", str(tmp_path), str(BASE / "SupporterSealGeometry.java"),
                    str(BASE / "GuitarEdgeGeometry.java"), str(BASE / "CollectibleGuitarOutline.java"), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "app.exteraless.badges.GuitarRenderProbe"], check=True)
    assert "new SupporterSealView(context, badge, kind" in (BASE / "SupporterSheet.java").read_text()
    assert "new SupporterSealView(context, badge," in (BASE / "SealCollectionActivity.java").read_text()
