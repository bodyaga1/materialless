import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.*;
import android.widget.FrameLayout;
import java.io.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

class AndroidUtilities { static float density; // EXTRACT_DP
}
class LayoutHelper { static final int MATCH_PARENT=-1; // EXTRACT_LAYOUT
}
class FloatingDockConfig { static String tr(String ru,String en){return en;} }
class Theme {
    interface ResourcesProvider {}
    static final int key_windowBackgroundGray=1,key_featuredStickers_addButton=2,key_windowBackgroundWhiteBlackText=3;
    static final int SELECTION=0xff1155aa;
    static int getColor(int key,ResourcesProvider ignored){return key==1?0xffded8d2:key==2?0xffb36e4d:SELECTION;}
}
class AppIconCell { // EXTRACT_DRAW
}
class ImageView extends android.widget.ImageView {
    int assignments;
    ImageView(Context c){super(c);}
    @Override public void setImageBitmap(Bitmap b){assignments++;super.setImageBitmap(b);}
}
class BitmapFactory {
    static int decodes;
    static Runnable afterDecode;
    static Bitmap decodeFile(String path){
        if(!path.equals(CustomAppIcon.allowedPath))throw new AssertionError("outside synthetic file");
        decodes++;
        Bitmap result=android.graphics.BitmapFactory.decodeFile(path);
        if(afterDecode!=null){Runnable action=afterDecode;afterDecode=null;action.run();}
        return result;
    }
}
class CustomAppIcon {
    // EXTRACT_FIELDS
    // EXTRACT_FILE_API
    static String allowedPath;
    static void begin(Context c){
        if(!"app.materialless.customiconpreviewtest".equals(c.getPackageName())||file(c).exists())throw new AssertionError("not a fresh synthetic fixture directory");
        allowedPath=file(c).getAbsolutePath();
    }
    static void verify(Context c){if(allowedPath==null||!allowedPath.equals(file(c).getAbsolutePath()))throw new AssertionError("outside fixture file");}
    // Local synthetic writer seam. No production shortcut, preferences or content resolver.
    static synchronized void replace(Context c,int color,boolean invalid) throws Exception {
        verify(c);File temporary=File.createTempFile("synthetic_icon_",".tmp",c.getFilesDir());
        try{
            try(FileOutputStream out=new FileOutputStream(temporary)){
                if(invalid)out.write(new byte[]{1,2,3,4});
                else{
                    Bitmap b=Bitmap.createBitmap(SIZE,SIZE,Bitmap.Config.ARGB_8888);
                    try{b.eraseColor(color);if(!b.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("PNG write failed");}
                    finally{b.recycle();}
                }
            }
            android.system.Os.rename(temporary.getAbsolutePath(),file(c).getAbsolutePath());
            imageRevision++;
        }finally{if(temporary.exists())temporary.delete();}
    }
    static synchronized void resetSynthetic(Context c){
        verify(c);File f=file(c);if(!f.exists())return;
        if(!f.delete())throw new AssertionError("synthetic delete failed");imageRevision++;
    }
    static synchronized void cleanup(Context c){if(allowedPath!=null){resetSynthetic(c);allowedPath=null;}}
}

public class CustomIconPreviewNativeTest extends Instrumentation {
    public static class Host extends Activity {}
    final static int FIRST=0xffb83d4b, SECOND=0xff258b68;
    int count;
    boolean customSelected;
    CustomCell cell;
    FrameLayout root;
    Theme.ResourcesProvider getResourceProvider(){return null;}
    int getThemedColor(int key){return Theme.getColor(key,null);}
    static int dp(float v){return AndroidUtilities.dp(v);}
    void check(boolean ok,String label){if(!ok)throw new AssertionError(label);count++;}
    interface Work{void run() throws Exception;}
    void ui(Work task){AtomicReference<Throwable> error=new AtomicReference<>();runOnMainSync(()->{try{task.run();}catch(Throwable e){error.set(e);}});if(error.get()!=null)throw new AssertionError(error.get());}
    // EXTRACT_CELL
    void stockPreview(CustomCell c){customSelected=false;View child=c; // EXTRACT_DISPATCH
    }
    void assertPhoto(CustomCell c,Integer expected,String tag){
        Drawable d=c.image.getDrawable();
        check(d==null||d instanceof BitmapDrawable,tag+" real bitmap drawable");
        Bitmap b=d==null?null:((BitmapDrawable)d).getBitmap();
        if(expected==null)check(b==null,tag+" no bitmap");
        else check(b!=null&&b.getWidth()==512&&b.getHeight()==512&&b.getPixel(256,256)==expected,tag+" real 512px PNG pixels");
        check(c.plus.getVisibility()==(expected==null?View.VISIBLE:View.GONE),tag+" plus state");
    }
    boolean border(CustomCell c){
        Bitmap b=Bitmap.createBitmap(c.getWidth(),c.getHeight(),Bitmap.Config.ARGB_8888);
        c.draw(new Canvas(b));boolean found=false;
        for(int y=0;y<Math.min(dp(4),b.getHeight());y++)for(int x=0;x<b.getWidth();x++){
            int pixel=b.getPixel(x,y);if(Color.alpha(pixel)>220&&(pixel&0xffffff)==(Theme.SELECTION&0xffffff))found=true;
        }
        b.recycle();return found;
    }
    void expectCounts(CustomCell c,int decodes,int assigns,String tag){check(BitmapFactory.decodes==decodes&&c.image.assignments==assigns,tag+" native decoder/assignment counts "+BitmapFactory.decodes+"/"+c.image.assignments);}
    void exercise(Host h) throws Exception {
        CustomAppIcon.begin(h);
        CustomAppIcon.replace(h,FIRST,false);long rev=CustomAppIcon.imageRevision();
        int d=BitmapFactory.decodes,a=cell.image.assignments;cell.bind();d++;a++;
        expectCounts(cell,d,a,"initial bind");assertPhoto(cell,FIRST,"initial bind");check(!cell.isSelected(),"initial selection");
        for(int i=0;i<20;i++){stockPreview(cell);check(!cell.isSelected(),"stock selection "+i);}
        expectCounts(cell,d,a,"20 repeated stock changes");
        customSelected=true;cell.bind();d++;a++;
        check(cell.isSelected()&&border(cell),"actual selected border");expectCounts(cell,d,a,"explicit custom refresh");
        stockPreview(cell);check(!cell.isSelected()&&!border(cell),"actual stock border removed");expectCounts(cell,d,a,"selection only");
        CustomAppIcon.replace(h,SECOND,false);check(CustomAppIcon.imageRevision()==rev+1,"physical replacement generation");rev++;
        stockPreview(cell);d++;a++;assertPhoto(cell,SECOND,"replacement");expectCounts(cell,d,a,"replacement rebind once");
        stockPreview(cell);expectCounts(cell,d,a,"replacement stable");
        cell.bind();d++;a++;expectCounts(cell,d,a,"explicit recycler rebind");
        CustomCell another=new CustomCell(h);int otherAssignments=another.image.assignments;another.bind();d++;
        expectCounts(another,d,otherAssignments+1,"new cell gets fresh bitmap");assertPhoto(another,SECOND,"new cell");
        CustomAppIcon.resetSynthetic(h);check(CustomAppIcon.imageRevision()==rev+1,"physical reset generation");rev++;
        stockPreview(cell);a++;expectCounts(cell,d,a,"reset reassign once without decode");assertPhoto(cell,null,"reset");
        stockPreview(cell);CustomAppIcon.resetSynthetic(h);expectCounts(cell,d,a,"absent stable");check(CustomAppIcon.imageRevision()==rev,"absent reset not a mutation");
        CustomAppIcon.replace(h,0,true);stockPreview(cell);d++;a++;assertPhoto(cell,null,"invalid PNG");expectCounts(cell,d,a,"invalid decode");
        stockPreview(cell);d++;a++;expectCounts(cell,d,a,"unreadable retry");
        CustomAppIcon.replace(h,FIRST,false);stockPreview(cell);d++;a++;assertPhoto(cell,FIRST,"readable again");
        BitmapFactory.afterDecode=()->{try{CustomAppIcon.replace(h,SECOND,false);}catch(Exception e){throw new AssertionError(e);}};
        cell.bind();d++;a++;assertPhoto(cell,FIRST,"decoded before replacement");check(cell.boundImageRevision==-1,"old decoded generation invalidated");
        stockPreview(cell);d++;a++;assertPhoto(cell,SECOND,"next native rebind sees latest generation");expectCounts(cell,d,a,"stale decode corrected once");
        stockPreview(cell);expectCounts(cell,d,a,"final stable");
    }
    @Override public void onCreate(Bundle args){start();}
    @Override public void onStart(){
        Host host=null;Throwable error=null;Bundle report=new Bundle();
        try{
            host=(Host)startActivitySync(new Intent(getTargetContext(),Host.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));Host h=host;
            ui(()->{AndroidUtilities.density=h.getResources().getDisplayMetrics().density;root=new FrameLayout(h);cell=new CustomCell(h);root.addView(cell,new FrameLayout.LayoutParams(dp(58),dp(AppIconCell.SIZE_DP),Gravity.CENTER));h.setContentView(root);});
            waitForIdleSync();
            long deadline=SystemClock.uptimeMillis()+3000;AtomicBoolean ready=new AtomicBoolean();
            do{ui(()->ready.set(cell.isAttachedToWindow()&&cell.isShown()&&h.hasWindowFocus()&&cell.getWidth()==dp(58)&&cell.getHeight()==dp(AppIconCell.SIZE_DP)));if(ready.get())break;SystemClock.sleep(25);}while(SystemClock.uptimeMillis()<deadline);
            check(ready.get(),"native cell not attached/laid out/focused");ui(()->exercise(h));
        }catch(Throwable e){error=e;}
        finally{if(host!=null){Host h=host;try{ui(()->{try{CustomAppIcon.cleanup(h);}finally{h.finish();}});}catch(Throwable e){if(error==null)error=e;}}}
        report.putString("stream",error==null?count+" Android custom icon preview checks passed; actual native decode/assignment counts; synthetic local PNG only":android.util.Log.getStackTraceString(error));
        finish(error==null?-1:0,report);
    }
}
