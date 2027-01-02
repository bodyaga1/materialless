package org.telegram.ui.Components;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import app.exteraless.camera.ZentibaRoundGeometry;

/** Curved, capability-bound logarithmic zoom stops and drag ruler. */
final class ZentibaZoomDial extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private float min=1,max=1,ratio=1,heldRatio=1,downX,radius;private boolean held;
    private double[] shape=ZentibaRoundGeometry.coefficients(0);
    private java.util.function.DoubleConsumer action;
    ZentibaZoomDial(Context c){super(c);setClickable(true);setFocusable(true);setContentDescription(app.exteraless.appearance.FloatingDockConfig.tr("Масштаб камеры","Camera zoom"));}
    void update(float min,float max,float current,double[] profile,float radius,java.util.function.DoubleConsumer action){
        this.min=Math.max(.1f,min);this.max=Math.max(this.min,max);if(!held)ratio=Math.max(this.min,Math.min(this.max,current));shape=profile;this.radius=radius;this.action=action;invalidate();
    }
    boolean containsTouch(float x,float y){return x>=0&&x<getWidth()&&y>=0&&y<getHeight();}
    private float z(float v){return (float)(Math.log(v)/Math.log(2));}
    private void select(float value){ratio=Math.max(min,Math.min(max,value));if(action!=null)action.accept(ratio);invalidate();}
    @Override public boolean onTouchEvent(MotionEvent e){
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:held=true;heldRatio=ratio;downX=e.getX();getParent().requestDisallowInterceptTouchEvent(true);invalidate();return true;
            case MotionEvent.ACTION_MOVE:select((float)(heldRatio*Math.pow(2,(downX-e.getX())/Math.max(1,getWidth()*.30f))));return true;
            case MotionEvent.ACTION_UP:if(Math.abs(e.getX()-downX)<org.telegram.messenger.AndroidUtilities.dp(6)){
                    select((float)Math.pow(2,Math.round(z(ratio)+(e.getX()-getWidth()/2)/(getWidth()*.30f))));super.performClick();}
                held=false;invalidate();return true;
            case MotionEvent.ACTION_CANCEL:held=false;invalidate();return true;
        }return true;
    }
    @Override public boolean performClick(){select((float)Math.pow(2,Math.round(z(ratio)+1)));return super.performClick();}
    private String label(float v){return String.format(java.util.Locale.US,"%.1f",v).replaceAll("\\.0$","");}
    @Override protected void onDraw(Canvas c){
        float w=getWidth(),h=getHeight(),cx=w/2,u=w/190f;double fit=ZentibaRoundGeometry.fit(shape);float start=z(min),end=z(max),current=z(ratio),step=.30f*w;
        p.setColor(0x70000000);p.setStyle(Paint.Style.FILL);c.drawCircle(cx,h*.58f,18*u,p);p.setTypeface(android.graphics.Typeface.MONOSPACE);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(15*u);
        for(int i=(int)Math.floor(start*10);i<=Math.ceil(end*10);i++){float zz=i/10f,x=cx+(zz-current)*step;if(zz<start-.001||zz>end+.001||Math.abs(x-cx)>w*.49f)continue;
            double a=Math.asin(ZentibaRoundGeometry.clamp((x-cx)/(Math.max(1,radius*fit)), -.9,.9));float y=h*.58f+(float)(radius*fit*(ZentibaRoundGeometry.edge(shape,a)*Math.cos(a)-ZentibaRoundGeometry.edge(shape,0)));
            if(held){p.setColor(0xccffffff);p.setStrokeWidth(i%10==0?1.8f*u:u);c.drawLine(x,y-23*u,x,y-(i%10==0?11:16)*u,p);}
            if(i%10==0&&Math.abs(x-cx)>22*u){p.setColor(0xffffffff);c.drawText(label((float)Math.pow(2,zz)),x,y+5*u,p);}}
        p.setColor(0xffffe14d);c.drawText(label(ratio)+"×",cx,h*.58f+5*u,p);
    }
}
