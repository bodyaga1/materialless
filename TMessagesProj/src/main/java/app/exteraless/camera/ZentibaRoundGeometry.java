package app.exteraless.camera;

import java.util.Arrays;

/** Android adaptation of Zentiba's supplied open CircleRecorder prototype.
 * Reference radial harmonics and retargetable analytic springs. */
public final class ZentibaRoundGeometry {
    public static final int CIRCLE=0, HEART=1, HEXAGON=2, SQUIRCLE=3, COUNT=4, POINTS=180, LONG=14;
    private static final double[][] SHAPES={
        {1}, {.977,.0174,-.0712,.0849,-.0053,.0209,-.0026,.0125,0,.0058,0,.0032,0,.0017},
        {1,0,.0019,0,0,0,.0469,0,0,0,0,0,.0066},
        {.9986,0,.0021,0,-.0736,0,0,0,.0053}
    };
    private static final double[] ROW={61.3,141.3,221,301};
    public static final float CONTROL_ROW_BOTTOM=151f, PAUSE_CENTER=381f;
    public static float selectorRoom(float opening){return 141.3f * (float)clamp(opening,0,1);}
    /** Keep the selector's right edge anchored; its left neighbors slide together
     * as the rail expands (including past the screen edge), never stack or fade. */
    public static float controlCenter(int index,float opening,boolean hasOnce){
        float room=selectorRoom(opening);
        // Saved Messages lacks view-once, so use that free slot instead of
        // needlessly pushing both camera controls completely outside the screen.
        if(index<2&&!hasOnce)room*= (141.3f-79.7f)/141.3f;
        return (float)ROW[index]-(index<3?room:room/2f);
    }
    private static final double[] PAUSE_WAIT={.045,.030,.015,0}, RESUME_WAIT={.045,.030,.015,0};
    private static final double[][] WAVES=new double[POINTS+1][LONG];
    static {
        for(int i=0;i<=POINTS;i++){double a=Math.PI+i*2*Math.PI/POINTS;for(int n=0;n<LONG;n++)WAVES[i][n]=Math.cos(n*a);}
    }
    private ZentibaRoundGeometry(){}
    public static double clamp(double x,double lo,double hi){return Math.max(lo,Math.min(hi,x));}
    public static double[] coefficients(int shape){return Arrays.copyOf(SHAPES[shape>=0&&shape<COUNT?shape:CIRCLE],LONG);}
    public static double edge(double[] values,double a){double r=0;for(int n=0;n<values.length;n++)r+=values[n]*Math.cos(n*a);return r;}
    public static double edgeAtIndex(double[] values,int i){double r=0;for(int n=0;n<LONG;n++)r+=values[n]*WAVES[i][n];return r;}
    public static boolean contains(double[] shape,double x,double y,double width,double height) {
        double r=Math.min(width,height)/2;if(r<=0)return false;
        double dx=x-width/2,dy=y-height/2,a=Math.atan2(-dx,dy);
        return Math.hypot(dx,dy)<=r*fit(shape)*edge(shape,a);
    }
    /** Fit inside valid pixels of Telegram's ordinary circular recording, avoiding black corners. */
    public static double fit(double[] values){double max=1;for(int i=0;i<POINTS;i++)max=Math.max(max,edgeAtIndex(values,i));return 1/max;}
    public static double[] spring(double from,double speed,double to,double t,double response,double damping){
        t=Math.max(0,t);
        double w=2*Math.PI/response,d=w*Math.sqrt(1-damping*damping),q=damping*w;
        double x=from-to,b=(speed+q*x)/d,e=Math.exp(-q*t),c=Math.cos(d*t),s=Math.sin(d*t);
        return new double[]{to+e*(x*c+b*s),e*((b*d-q*x)*c-(x*d+q*b)*s)};
    }
    public static final class ShapeMotion {
        private double[] x=coefficients(CIRCLE),v=new double[LONG],goal=x.clone();
        private double since;private int selected=CIRCLE;
        public int selected(){return selected;}
        public double[] at(double time){double[] out=new double[LONG];for(int i=0;i<LONG;i++)out[i]=spring(x[i],v[i],goal[i],time-since,.46,.64)[0];return out;}
        public void to(int shape,double now){
            if(shape<0||shape>=COUNT||shape==selected)return;
            for(int i=0;i<LONG;i++){double[] p=spring(x[i],v[i],goal[i],now-since,.46,.64);x[i]=p[0];v[i]=p[1];}
            selected=shape;goal=coefficients(shape);since=now;
        }
        public void reset(int shape,double time){selected=shape;x=coefficients(shape);v=new double[LONG];goal=x.clone();since=time;}
        public boolean moving(double time){return time-since<.95;}
    }
    public static double selector(double elapsed,boolean opening){return opening?spring(0,0,1,elapsed,.375,.833)[0]:spring(1,0,0,elapsed,.38,.8)[0];}
    public static double rowCollapse(int index,double elapsed,boolean paused){return paused?spring(0,0,1,elapsed-PAUSE_WAIT[index],.295,.99)[0]:spring(1,0,0,elapsed-RESUME_WAIT[index],.361,.72)[0];}
    public static double drop(double elapsed,boolean paused){return paused?spring(0,0,1,elapsed,.29,.99)[0]:spring(1,0,0,elapsed,.3,.8)[0];}
    public static double pourProgress(double t,double v,boolean reverse){
        v=clamp(v,0,1);if(reverse)return 1-Math.pow(clamp(t/.3*1.5-.5*(1-v),0,1),2);
        double w=25*Math.max(0,t-.055*Math.pow(v,1.35));return 1-Math.exp(-w)*(1+.91*w);
    }
    public static void pourPoint(float[] result,int index,double px,double py,double cx,double cy,double r,
                                 double fromX,double fromY,double t,boolean reverse){
        double lx=-.5,ly=-.866,far=cx*lx+cy*ly+r*1.05,k=pourProgress(t,(far-px*lx-py*ly)/(r*2.1),reverse);
        result[index]=(float)(fromX+(cx-fromX)*Math.pow(k,1.33)+(px-cx)*Math.pow(k,1.14));
        result[index+1]=(float)(fromY+(py-fromY)*Math.pow(k,1.09));
    }
}
