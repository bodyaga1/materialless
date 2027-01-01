package app.exteraless.camera;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.SystemClock;

/** Actual clipped camera preview and diagonal genie mesh, not a synthetic frame. */
public final class ZentibaRoundVisual {
    private static final int MESH=32;
    private final Path path=new Path(),progress=new Path();
    private final Paint stroke=new Paint(Paint.ANTI_ALIAS_FLAG), bitmapPaint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final float[] mesh=new float[(MESH+1)*(MESH+1)*2],point=new float[2];
    public final ZentibaRoundGeometry.ShapeMotion motion=new ZentibaRoundGeometry.ShapeMotion();
    public static double now(){return SystemClock.uptimeMillis()/1000.0;}
    public int selected(){return motion.selected();}
    public void reset(int value){motion.reset(value,now()-2);}
    public void choose(int shape){motion.to(shape,now());}
    public boolean moving(){return motion.moving(now());}
    public void outline(Path target,double[] values,float cx,float cy,float radius){
        target.reset();double r=radius*ZentibaRoundGeometry.fit(values);
        for(int i=0;i<=ZentibaRoundGeometry.POINTS;i++){double a=Math.PI+i*2*Math.PI/ZentibaRoundGeometry.POINTS,e=r*ZentibaRoundGeometry.edgeAtIndex(values,i);
            float x=(float)(cx-e*Math.sin(a)),y=(float)(cy+e*Math.cos(a));if(i==0)target.moveTo(x,y);else target.lineTo(x,y);}
        target.close();
    }
    public void clip(Canvas c,float x,float y,float width,float height){
        outline(path,motion.at(now()),x+width/2,y+height/2,Math.min(width,height)/2);c.clipPath(path);
    }
    public void rim(Canvas c,float x,float y,float r,float px,float alpha){
        outline(path,motion.at(now()),x,y,r);stroke.setStyle(Paint.Style.STROKE);stroke.setStrokeWidth(px);
        stroke.setShader(new LinearGradient(x-r,y-r,x+r,y+r,0xbfffffff,0x38ffffff,Shader.TileMode.CLAMP));
        stroke.setAlpha(Math.round(alpha*255));c.drawPath(path,stroke);stroke.setShader(null);
    }
    public void under(Canvas c,float cx,float cy,float radius,float fraction,float unit,float alpha){
        double[] shape=motion.at(now());double r=radius*ZentibaRoundGeometry.fit(shape),gap=unit*20,half=unit*60/(r+gap);
        stroke.setShader(null);stroke.setStyle(Paint.Style.STROKE);stroke.setStrokeCap(Paint.Cap.ROUND);stroke.setStrokeWidth(unit*3.4f);
        for(int j=0;j<2;j++){double to=j==0?half:-half+2*half*ZentibaRoundGeometry.clamp(fraction,0,1);if(to<=-half+.001)continue;progress.reset();
            for(int i=0;i<=24;i++){double a=-half+(to+half)*i/24,rr=r*ZentibaRoundGeometry.edge(shape,a)+gap;float x=(float)(cx+rr*Math.sin(a)),y=(float)(cy+rr*Math.cos(a));if(i==0)progress.moveTo(x,y);else progress.lineTo(x,y);}
            stroke.setColor(0xffffffff);stroke.setAlpha((int)(255*alpha*(j==0?.42:1)));c.drawPath(progress,stroke);}
    }
    public void pour(Canvas c,Bitmap bitmap,float cx,float cy,float radius,float fromX,float fromY,double t,boolean reverse){
        double[] values=motion.at(now());double r=radius*ZentibaRoundGeometry.fit(values);path.reset();
        for(int i=0;i<=ZentibaRoundGeometry.POINTS;i++){double a=Math.PI+i*2*Math.PI/ZentibaRoundGeometry.POINTS,e=r*ZentibaRoundGeometry.edgeAtIndex(values,i);
            ZentibaRoundGeometry.pourPoint(point,0,cx-e*Math.sin(a),cy+e*Math.cos(a),cx,cy,radius,fromX,fromY,t,reverse);if(i==0)path.moveTo(point[0],point[1]);else path.lineTo(point[0],point[1]);}
        path.close();int saved=c.save();c.clipPath(path);
        // Fit captured circular pixels exactly to final bounds: don't zoom them on handoff.
        float side=radius*2;
        for(int y=0;y<=MESH;y++)for(int x=0;x<=MESH;x++){int i=(y*(MESH+1)+x)*2;
            ZentibaRoundGeometry.pourPoint(mesh,i,cx-side/2+side*x/MESH,cy-side/2+side*y/MESH,cx,cy,radius,fromX,fromY,t,reverse);}
        c.drawBitmapMesh(bitmap,MESH,MESH,mesh,0,null,0,bitmapPaint);c.restoreToCount(saved);
    }
}
