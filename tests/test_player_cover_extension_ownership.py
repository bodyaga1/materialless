"""Artwork extension creates private software bitmaps; failed builds must release them."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

SOURCE = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/player/PlayerSheet.java"


@pytest.mark.skipif(not shutil.which("javac") or not shutil.which("java"), reason="requires JDK")
@pytest.mark.parametrize("scenario", [
    "software_success", "hardware_success", "hardware_copy_null",
    "hardware_copy_throw", "create_fail", "draw_fail", "blur_fail", "mask_fail",
])
def test_extension_releases_only_private_temporary_bitmaps(tmp_path, scenario):
    sheet = SOURCE.read_text(encoding="utf-8")
    methods = "\n".join(java_block(sheet, signature, after="private class CoverScrim") for signature in (
        "private int extensionFade(", "private Bitmap buildExtension("))
    harness = """
class CoverExtensionProbe {
    static String scenario;
    static int dp(float d){return (int)Math.ceil(d);}
    static class Build {static class VERSION {static int SDK_INT=28;}}
    static class Bitmap {
        enum Config {HARDWARE,ARGB_8888}
        final Config config;
        final int width,height;
        int recycles;
        static Bitmap copy,output;
        Bitmap(int w,int h,Config c){width=w;height=h;config=c;}
        Config getConfig(){return config;}
        int getWidth(){return width;}
        int getHeight(){return height;}
        boolean isRecycled(){return recycles>0;}
        void recycle(){if(recycles!=0)throw new AssertionError("double recycle");recycles++;}
        Bitmap copy(Config c,boolean mutable){
            if(scenario.equals("hardware_copy_null"))return null;
            if(scenario.equals("hardware_copy_throw"))throw new IllegalStateException("copy");
            return copy=new Bitmap(width,height,c);
        }
        static Bitmap createBitmap(int w,int h,Config c){
            if(scenario.equals("create_fail"))throw new OutOfMemoryError("allocate");
            return output=new Bitmap(w,h,c);
        }
    }
    static class Rect{Rect(int l,int t,int r,int b){}}
    static class Shader{enum TileMode{CLAMP}}
    static class LinearGradient extends Shader{
        LinearGradient(float x0,float y0,float x1,float y1,int start,int end,TileMode mode){}
    }
    static class PorterDuff {enum Mode{DST_IN}}
    static class PorterDuffXfermode{PorterDuffXfermode(PorterDuff.Mode mode){}}
    static class Paint{
        static final int FILTER_BITMAP_FLAG=2;
        Paint(){}
        Paint(int flags){}
        void setShader(Shader shader){}
        void setXfermode(PorterDuffXfermode mode){}
    }
    static class Canvas {
        final Bitmap target;
        Canvas(Bitmap b){target=b;}
        void drawBitmap(Bitmap b,Rect source,Rect dest,Paint paint){
            if(b.isRecycled()||target.isRecycled())throw new AssertionError("premature recycle");
            if(scenario.equals("draw_fail"))throw new IllegalStateException("draw");
        }
        void save(){}
        void scale(float sx,float sy,float px,float py){}
        void restore(){}
        void drawRect(float l,float t,float r,float b,Paint paint){
            if(target.isRecycled())throw new AssertionError("premature recycle");
            if(scenario.equals("mask_fail"))throw new IllegalStateException("mask");
        }
    }
    static class Utilities {
        static int blurs;
        static void stackBlurBitmap(Bitmap b,int size){
            if(b.isRecycled())throw new AssertionError("premature output recycle");
            if(++blurs==2&&scenario.equals("blur_fail"))throw new IllegalStateException("blur");
        }
    }
    final Bitmap extension=new Bitmap(32,48,Bitmap.Config.ARGB_8888); // already displayed; caller owns lifetime
    int extensionFadeRows=77;
    // METHODS
    static void check(boolean yes,String reason){if(!yes)throw new AssertionError(reason);}
    public static void main(String[] args){
        scenario=args[0];
        boolean hardware=!scenario.equals("software_success");
        if(!hardware)Build.VERSION.SDK_INT=24;
        CoverExtensionProbe builder=new CoverExtensionProbe();
        Bitmap source=new Bitmap(1024,768,hardware?Bitmap.Config.HARDWARE:Bitmap.Config.ARGB_8888);
        int[] rows = new int[]{77};
        Bitmap result=builder.buildExtension(source,360,360,220,rows);
        boolean success=scenario.endsWith("_success");
        check(source.recycles==0,"caller-owned artwork recycled");
        check(builder.extension.recycles==0,"displayed prior extension recycled");
        if(success){
            check(result!=null&&result==Bitmap.output&&result.recycles==0,"returned extension absent or recycled");
            check(result.width==32&&result.height==23&&rows[0]==7,"extension geometry changed");
        }else{
            check(result==null&&rows[0]==77,"failed build altered cached fade geometry");
            if(Bitmap.output!=null)check(Bitmap.output.recycles==1,"discarded output not recycled");
        }
        if(Bitmap.copy!=null)check(Bitmap.copy!=source&&Bitmap.copy.recycles==1,"temporary hardware clone not recycled");
        else check(!hardware||scenario.startsWith("hardware_copy_"),"hardware source was never copied");
    }
}
"""
    java = tmp_path / "CoverExtensionProbe.java"
    java.write_text(harness.replace("// METHODS", methods), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path), str(java)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "CoverExtensionProbe", scenario], check=True)
