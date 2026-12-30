"""Regression coverage for outgoing delivery checks, including inconsistent pack sizes."""
from pathlib import Path
import subprocess

from java_source import java_block

SOURCE = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui/Cells/ChatMessageCell.java"


def test_real_status_draw_path_keeps_native_slots_and_shared_state(tmp_path):
    source = SOURCE.read_text()
    methods = "\n".join(java_block(source, method) for method in (
        "private static int statusCheckSize(",
        "private static void drawStatusCheck(",
        "private void drawStatusDrawable(",
        "public int getChecksY(",
    ))
    probe = tmp_path / "MessageStatus.java"
    probe.write_text(r'''
import java.util.*;
public class MessageStatus {
    static float density=1f;
    static int dp(float v) { return (int)Math.ceil(v*density); }
    static class Rect {
        int left,top,right,bottom;
        void set(int l,int t,int r,int b) {left=l;top=t;right=r;bottom=b;}
        int centerX(){return (left+right)/2;}
        int centerY(){return (top+bottom)/2;}
    }
    static class RectF { void set(float... v){} }
    static class Canvas {
        float tx,ty,scale=1f, cx,cy;
        ArrayList<float[]> stack = new ArrayList<>();
        ArrayList<Draw> drawn = new ArrayList<>();
        int save(){int count=stack.size()+1;stack.add(new float[]{tx,ty,scale,cx,cy});return count;}
        void translate(float x,float y){tx+=x;ty+=y;}
        void scale(float x,float y,float a,float b){scale*=x;cx=a;cy=b;}
        void restore(){float[] v=stack.remove(stack.size()-1);tx=v[0];ty=v[1];scale=v[2];cx=v[3];cy=v[4];}
        void restoreToCount(int count){while(stack.size()>=count) restore();}
        void drawRoundRect(Object r,int x,int y,Object p){}
    }
    record Draw(String key,int l,int t,int r,int b,int alpha,float shift,float scale){}
    static class Drawable {
        String key; int w,h,alpha=173; boolean fail;
        Rect bounds = new Rect();
        Drawable(String key,int w,int h){this.key=key;this.w=w;this.h=h;bounds.set(7,8,90,100);}
        int getIntrinsicWidth(){return w;}
        int getIntrinsicHeight(){return h;}
        Rect getBounds(){return bounds;}
        void setBounds(int l,int t,int r,int b){bounds.set(l,t,r,b);}
        int getAlpha(){return alpha;}
        void setAlpha(int a){alpha=a;}
        void draw(Canvas canvas){
            canvas.drawn.add(new Draw(key,bounds.left,bounds.top,bounds.right,bounds.bottom,alpha,canvas.tx,canvas.scale));
            if(fail) throw new IllegalStateException("simulated failure");
        }
        void verifyRestored(){
            if(alpha!=173 || bounds.left!=7 || bounds.top!=8 || bounds.right!=90 || bounds.bottom!=100) throw new AssertionError("shared state leaked "+key);
        }
    }
    static class MsgClockDrawable extends Drawable {MsgClockDrawable(){super("clock",12,12);} void setColor(int c){}}
    static class Paint { int getAlpha(){return 255;}void setAlpha(int a){} }
    static class Theme {
        static final int key_chat_serviceText=0,key_chat_mediaSentClock=1,key_chat_outSentClock=2;
        static final String key_drawable_msgStickerCheck="sticker",
            key_drawable_msgOutCheckReadSelected="readSelected",key_drawable_msgOutCheckRead="read",
            key_drawable_msgOutCheckSelected="sentSelected",key_drawable_msgOutCheck="sent",
            key_drawable_msgStickerHalfCheck="stickerHalf",key_drawable_msgOutHalfCheckSelected="halfSelected",key_drawable_msgOutHalfCheck="half";
        static final Drawable chat_msgMediaCheckDrawable=new Drawable("media",24,24),
            chat_msgMediaHalfCheckDrawable=new Drawable("mediaHalf",12,12),chat_msgErrorDrawable=new Drawable("error",12,12);
        static final MsgClockDrawable chat_msgClockDrawable=new MsgClockDrawable();
        static final Paint chat_msgErrorPaint=new Paint();
    }
    static final int DOCUMENT_ATTACH_TYPE_ROUND=1;
    int documentAttachType=0,layoutWidth=500;
    float drawTimeY=200f, additionalTimeOffsetY, stickerTimeOffsetX=3;
    boolean drawPinnedBottom,pinnedBottom,pinnedTop,media,sticker;
    class CurrentMessage {
        boolean isRoundOnce(){return false;}
        boolean isAnyKindOfSticker(){return sticker;}
        boolean shouldDrawWithoutBackground(){return sticker;}
    }
    CurrentMessage currentMessageObject=new CurrentMessage();
    class Reactions {float getCurrentTotalHeight(float p){return 0;}}
    class Transition {float animateChangeProgress=1f;}
    Reactions reactionsLayoutInBubble=new Reactions();
    Transition transitionParams=new Transition();
    RectF rect = new RectF();
    float timeAlpha=0.8f;
    Map<String,Drawable> drawables=new HashMap<>();
    Drawable getThemedDrawable(String key){return drawables.computeIfAbsent(key,k->new Drawable(k,k.toLowerCase().contains("half")?12:24,k.toLowerCase().contains("half")?12:24));}
    boolean shouldDrawTimeOnMedia(){return media;}
    int getThemedColor(int c){return c;}
    float getVideoTranscriptionProgress(){return 0;}
    float getPhotoBottom(){return 210;}
    void invalidate(){}
    static void setDrawableBounds(Drawable d,float x,float y){d.setBounds((int)x,(int)y,(int)x+d.w,(int)y+d.h);}
    METHODS
    static void check(boolean value,String what){if(!value)throw new AssertionError(what);}
    public static void main(String[] args) {
        for(float d:new float[]{.75f,1f,1.5f,2f,2.625f,3.5f,4f}) {
            density=d;
            for(boolean media:new boolean[]{false,true}) for(boolean sticker:new boolean[]{false,true})
            for(boolean selected:new boolean[]{false,true}) for(boolean big:new boolean[]{false,true})
            for(boolean pinned:new boolean[]{false,true}) for(boolean read:new boolean[]{false,true})
            for(float progress:new float[]{-.8f,0f,.3f,1f,2f,Float.NaN}) for(boolean move:new boolean[]{false,true}) {
                MessageStatus owner=new MessageStatus();
                owner.media=media;owner.sticker=sticker&&media;owner.pinnedBottom=pinned;
                Canvas canvas=new Canvas();
                owner.drawStatusDrawable(canvas,read,true,false,false,.6f,big,-4,210,progress,move,selected);
                check(canvas.drawn.size()==(read?2:1),"draw count");
                Draw first=canvas.drawn.get(0);
                String expected=media?(sticker?"sticker":"media"):(read?(selected?"readSelected":"read"):(selected?"sentSelected":"sent"));
                check(first.key.equals(expected),"original pack/provider drawable");
                int size=dp(12);
                check(first.r-first.l==size && first.b-first.t==size,"oversized primary");
                if(read){
                    Draw half=canvas.drawn.get(1);
                    check(half.r-half.l==size && half.b-half.t==size,"mismatched half check");
                    check(half.b==first.b,"baseline");
                    check(half.l-first.l>=dp(2) && half.l-first.l<=dp(6),"spacing");
                }
                check(first.scale>=.5f && first.scale<=1f,"bounded animation");
                check(first.shift>=0 && first.shift<=dp(5),"bounded move animation");
                check(first.alpha>=0 && first.alpha<=153,"bounded alpha");
                check(canvas.stack.isEmpty() && canvas.tx==0 && canvas.scale==1f,"canvas state");
                for(Drawable drawable:owner.drawables.values()) drawable.verifyRestored();
                Theme.chat_msgMediaCheckDrawable.verifyRestored();Theme.chat_msgMediaHalfCheckDrawable.verifyRestored();
                check(owner.getChecksY()==(int)(owner.drawTimeY-size),"hint anchor");
            }
        }
        density=2.625f;
        Canvas canvas=new Canvas();
        Drawable odd=new Drawable("wide pack",400,80);
        drawStatusCheck(canvas,odd,200,100,1f,1f,0f);
        Draw fitted=canvas.drawn.get(0);
        check(fitted.r-fitted.l==dp(12) && fitted.b-fitted.t<dp(12),"aspect preservation");
        odd.verifyRestored();
        Drawable unsized=new Drawable("vector",-1,-1);
        drawStatusCheck(canvas,unsized,200,100,1f,1f,0f);
        Draw vector=canvas.drawn.get(1);
        check(vector.r-vector.l==dp(12) && vector.b-vector.t==dp(12),"unsized vector");
        unsized.verifyRestored();
        Drawable fail=new Drawable("broken",24,24);
        fail.fail=true;
        try {drawStatusCheck(canvas,fail,200,100,.5f,.5f,5f);throw new AssertionError("missing exception");}
        catch(IllegalStateException expected){}
        fail.verifyRestored();
        check(canvas.stack.isEmpty() && canvas.tx==0 && canvas.scale==1f,"failed draw state");
    }
}
'''.replace("METHODS", methods))
    subprocess.run(["javac", "-d", str(tmp_path), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "MessageStatus"], check=True)


def test_checks_are_drawn_by_actual_message_cell_and_keep_native_status_animation():
    source = SOURCE.read_text()
    status = java_block(source, "private void drawStatusDrawable(")
    assert "drawStatusCheck(canvas, drawable, right, bottom" in status
    for line in status.splitlines():
        # Clock/error use their own native metrics; the two check branches must not.
        if "drawStatusCheck" in line:
            assert "getIntrinsic" not in line
    assert "drawStatusDrawable(canvas, drawCheck1, drawCheck2" in source
    animator = java_block(source, "private void createStatusDrawableAnimator(")
    assert "statusDrawableAnimator.setDuration(220)" in animator
    assert "statusDrawableAnimator.setInterpolator(CubicBezierInterpolator.DEFAULT)" in animator
    assert "statusDrawableAnimator.setDuration(150)" in animator
