package app.exteraless.badges;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;

import org.telegram.messenger.FileLog;

/** Transparent GPU layer for the large seal viewer. Render only changed poses.
 * EGL and buffers belong to the surface's worker thread; never block teardown
 * on the UI thread, including a dismissed sheet while a frame is being swapped. */
final class ClaudeOrangeModelView extends TextureView implements TextureView.SurfaceTextureListener {
    private RenderThread target;
    private float yaw,pitch;
    private boolean ready, failed;
    private final Runnable redrawHost;

    ClaudeOrangeModelView(Context context,Runnable redrawHost) {
        super(context);
        this.redrawHost=redrawHost;
        setOpaque(false);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setSurfaceTextureListener(this);
    }

    boolean isReady() { return ready && !failed; }
    boolean hasFailed() { return failed; }
    void pose(float yaw,float pitch) {
        this.yaw=yaw; this.pitch=pitch;
        RenderThread run=target;
        if(run!=null && !failed) run.request(yaw,pitch);
    }

    @Override public boolean onTouchEvent(MotionEvent event) { return false; }
    @Override public void onSurfaceTextureAvailable(SurfaceTexture texture,int width,int height) {
        ready=false; failed=false;
        if(target!=null) target.stop();
        target=new RenderThread(new Surface(texture),getContext().getApplicationContext(),width,height);
        target.request(yaw,pitch);
    }
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture,int width,int height) {
        if(target!=null) {
            target.setSize(width,height);
            target.request(yaw,pitch);
        }
    }
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
        ready=false;
        RenderThread old=target;
        target=null;
        if(old!=null) old.stop();
        // TextureView abandons its consumer immediately; worker owns Surface.
        redrawHost.run();
        return true;
    }
    @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) {
        if(!ready && target!=null && target.hasFrame && !failed) {
            ready=true; redrawHost.run();
        }
    }
    private void error(RenderThread run) {
        post(()->{
            if(target!=run) return;
            ready=false; failed=true;
            target=null; run.stop(); redrawHost.run();
        });
    }

    private final class RenderThread {
        final Surface surface;
        final Context context;
        final HandlerThread thread;
        final Handler handler;
        volatile boolean valid=true, hasFrame;
        private final Object lock=new Object();
        private boolean queued;
        private float pendingYaw,pendingPitch;
        private int pendingWidth,pendingHeight;
        private float lastYaw=Float.NaN,lastPitch=Float.NaN;
        private int lastWidth,lastHeight;
        private EGLDisplay display=EGL14.EGL_NO_DISPLAY;
        private EGLContext eglContext=EGL14.EGL_NO_CONTEXT;
        private EGLSurface eglSurface=EGL14.EGL_NO_SURFACE;
        private ClaudeOrangeGpu gpu;
        private final int[] size=new int[1];
        RenderThread(Surface surface,Context context,int width,int height) {
            this.surface=surface;this.context=context;
            pendingWidth=width;pendingHeight=height;
            thread=new HandlerThread("ClaudeOrangeRender");
            thread.start();handler=new Handler(thread.getLooper());
        }
        void setSize(int w,int h) { synchronized(lock) {pendingWidth=w;pendingHeight=h;} }
        void request(float yaw,float pitch) {
            synchronized(lock) {
                if(!valid) return;
                pendingYaw=yaw;pendingPitch=pitch;
                if(!queued){queued=true;handler.post(this::render);}
            }
        }
        void stop() {
            synchronized(lock) {
                if(!valid) return;
                valid=false;
                handler.removeCallbacksAndMessages(null);
                handler.post(()->{try {destroy();}finally{surface.release();thread.quitSafely();}});
            }
        }
        private void initialize() throws Exception {
            display=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] version=new int[2];
            if(!EGL14.eglInitialize(display,version,0,version,1)) throw new IllegalStateException("EGL initialize");
            EGLConfig config=null;
            // MSAA when supported; the same full-resolution shader on older GPUs.
            for(int samples:new int[]{4,0}) {
                int[] attributes={EGL14.EGL_RENDERABLE_TYPE,0x40,EGL14.EGL_SURFACE_TYPE,EGL14.EGL_WINDOW_BIT,
                        EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_ALPHA_SIZE,8,
                        EGL14.EGL_DEPTH_SIZE,16,EGL14.EGL_SAMPLE_BUFFERS,samples>0?1:0,EGL14.EGL_SAMPLES,samples,EGL14.EGL_NONE};
                EGLConfig[] configs=new EGLConfig[1];int[] count=new int[1];
                if(EGL14.eglChooseConfig(display,attributes,0,configs,0,1,count,0)&&count[0]>0){config=configs[0];break;}
            }
            if(config==null) throw new IllegalStateException("EGL configuration");
            eglContext=EGL14.eglCreateContext(display,config,EGL14.EGL_NO_CONTEXT,new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION,3,EGL14.EGL_NONE},0);
            eglSurface=EGL14.eglCreateWindowSurface(display,config,surface,new int[]{EGL14.EGL_NONE},0);
            if(eglContext==EGL14.EGL_NO_CONTEXT||eglSurface==EGL14.EGL_NO_SURFACE
                    ||!EGL14.eglMakeCurrent(display,eglSurface,eglSurface,eglContext)) throw new IllegalStateException("EGL surface");
            EGL14.eglSwapInterval(display,0);
            gpu=new ClaudeOrangeGpu(context);
        }
        private void render() {
            float y,p;int w,h;
            synchronized(lock){queued=false;if(!valid)return;y=pendingYaw;p=pendingPitch;w=pendingWidth;h=pendingHeight;}
            if(w<=0||h<=0) return;
            if(hasFrame && lastYaw==y && lastPitch==p && lastWidth==w && lastHeight==h) return;
            try {
                if(gpu==null) initialize();
                if(!valid)return;
                if(EGL14.eglQuerySurface(display,eglSurface,EGL14.EGL_WIDTH,size,0)) w=size[0];
                if(EGL14.eglQuerySurface(display,eglSurface,EGL14.EGL_HEIGHT,size,0)) h=size[0];
                if(w<=0||h<=0)return;
                gpu.draw(w,h,y,p);
                if(!valid)return;
                if(!EGL14.eglSwapBuffers(display,eglSurface)) throw new IllegalStateException("EGL swap");
                hasFrame=true;lastYaw=y;lastPitch=p;lastWidth=w;lastHeight=h;
            } catch(Exception e) {
                if(valid){FileLog.e(e);error(this);}
            }
        }
        private void destroy() {
            // Deleting this single owned EGL context releases every GL object.
            gpu=null;
            if(display!=EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(display,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT);
                if(eglSurface!=EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display,eglSurface);
                if(eglContext!=EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display,eglContext);
                EGL14.eglTerminate(display);
                EGL14.eglReleaseThread();
            }
        }
    }
}
