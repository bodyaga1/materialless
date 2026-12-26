import app.exteraless.appearance.InterfaceFonts;
import static app.exteraless.appearance.InterfaceFonts.*;
import app.exteraless.features.BuiltInFeatures;
import android.content.Context;
import android.content.FontPrefs;
import android.graphics.Typeface;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Actual InterfaceFonts legacy APIs, synthetic prefs and fake Android glyph loader only. */
public class InterfaceFontsCompatibilityFixture {
    static FontPrefs prefs;static File root;
    static void same(Object actual,Object expected,String label){if(!Objects.equals(actual,expected))throw new AssertionError(label+": actual="+actual+" expected="+expected);}
    static void check(boolean value,String label){if(!value)throw new AssertionError(label);}
    static void init(String path){root=new File(path);Context context=new Context(root);ApplicationLoader.applicationContext=context;prefs=context.prefs;BuiltInFeatures.enabled=true;}
    static void committed(int family,int weight,String label){same(prefs.disk.get("family"),family,label+" persisted family");same(prefs.disk.get("weight_"+family),weight,label+" persisted weight");same(selected(),family,label+" selected family");same(weight(family),weight,label+" selected weight");same(prefs.applies,0,"legacy apply persists synchronously");}
    static ByteArrayInputStream syntheticFont(){
        // Header-shaped synthetic bytes for the platform Typeface stub. This is
        // not a real usable font and never enters a real Android font parser.
        java.nio.ByteBuffer b=java.nio.ByteBuffer.allocate(28);b.putInt(0x00010000).putShort((short)1);return new ByteArrayInputStream(b.array());
    }
    static InterfaceFonts.Preview preparePreview()throws IOException{return InterfaceFonts.prepare(syntheticFont());}
    static File localFile(int slot){String name=(String)prefs.memory.get(slot==CUSTOM?"local_face":"local_face"+(slot-CUSTOM));return name==null?null:new File(new File(root,"interface-fonts"),name);}
    static int files(){File dir=new File(root,"interface-fonts");String[] names=dir.list();return names==null?0:names.length;}
    static void builtins(){
        same(selected(),DEFAULT,"default selection before writes");check(resolve(AndroidUtilities.TYPEFACE_ROBOTO_REGULAR)==null,"unchanged default uses legacy font resolver");
        int nth=0;for(int f=DEFAULT;f<=LAST_FAMILY;f++){
            if(isLocalFamily(f))continue;int w=nth++%3;
            check(InterfaceFonts.apply(f,w,null),"normal built-in/bundled font apply "+f);committed(f,w,"font "+f);
            check(sample(f,w,false,null)!=null&&sample(f,w,true,null)!=null,"normal sampled regular/bold "+f);
        }
        same(AndroidUtilities.clears,nth,"one cache clear per real apply");same(Theme.refreshes,nth,"one font refresh per real apply");same(files(),0,"nonlocal fonts create no local files");
        prefs.seed("weight_"+ROBOTO,SEMIBOLD);check(apply(ROBOTO,null),"legacy short wrapper uses stored per-family weight");committed(ROBOTO,SEMIBOLD,"Roboto saved weight");
        prefs.seed("weight_"+SYSTEM,999);same(weight(SYSTEM),BOLD,"legacy malformed stored weight clamped");prefs.seed("weight_"+SYSTEM,-15);same(weight(SYSTEM),REGULAR,"legacy negative weight clamped");
        same(weight(ROBOTO),SEMIBOLD,"independent weights preserved");check(resolve("unrelated-demo-path")==null,"unrelated typeface resolver path remains untouched");
        same(applyChecked(CONDENSED,BOLD,null),ApplyResult.APPLIED,"checked API retains ordinary built-in selection");committed(CONDENSED,BOLD,"checked Condensed");
    }
    static void previewAndLocal()throws Exception{
        check(apply(ROBOTO,SEMIBOLD,null),"existing built-in applied");Map<String,Object> before=new HashMap<>(prefs.disk);
        var discard=preparePreview();same(files(),1,"preview creates one private file");same(prefs.disk,before,"preview does not persist settings");same(selected(),ROBOTO,"preview does not change active choice");discard.discard();same(files(),0,"unselected preview can be discarded");
        var first=preparePreview();check(apply(CUSTOM,BOLD,first),"authorized local preview applies");committed(CUSTOM,BOLD,"first local slot");File saved=localFile(CUSTOM);check(saved!=null&&saved.isFile()&&hasSavedFont(CUSTOM),"first saved slot points to a real private file");check(local(CUSTOM)==first.face,"confirmed prepared preview retains exact face identity");first.discard();check(saved.exists(),"committed preview cannot discard referenced face");
        var next=preparePreview();check(apply(CUSTOM+1,REGULAR,next),"second empty local slot applies");committed(CUSTOM+1,REGULAR,"second local slot");File other=localFile(CUSTOM+1);check(saved.isFile()&&other.isFile()&&!saved.equals(other),"independent slots and files retained");
        check(apply(CUSTOM,SEMIBOLD,null),"saved local font can be reapplied without preview");committed(CUSTOM,SEMIBOLD,"saved first local");check(local(CUSTOM).name.equals(saved.getAbsolutePath()),"active local face corresponds to saved key and file");
        check(delete(CUSTOM+1),"legacy inactive slot delete succeeds");check(!other.exists()&&saved.exists()&&selected()==CUSTOM,"inactive delete preserves active font and file");check(delete(CUSTOM),"legacy active slot delete succeeds");check(!saved.exists()&&selected()==DEFAULT&&!prefs.disk.containsKey("local_face"),"active delete returns to default and removes only selected slot");
    }
    static void classic()throws Exception{
        var preview=preparePreview();check(apply(CUSTOM+2,SEMIBOLD,preview),"last local slot applies");File saved=localFile(CUSTOM+2);Map<String,Object> before=new HashMap<>(prefs.disk);int commits=prefs.commits;
        BuiltInFeatures.enabled=false;same(selected(),DEFAULT,"Classic masks but does not erase raw font");check(resolve(AndroidUtilities.TYPEFACE_ROBOTO_REGULAR)==null,"Classic returns legacy resolver");same(weight(CUSTOM+2),SEMIBOLD,"hidden weight retained");check(hasSavedFont(CUSTOM+2)&&local(CUSTOM+2)!=null,"saved local available for explicit preview without committing");same(prefs.commits,commits,"Classic reads never write");same(prefs.disk,before,"dormant family and local filename unchanged");
        BuiltInFeatures.enabled=true;committed(CUSTOM+2,SEMIBOLD,"re-enabled Classic restores previous font");check(local(CUSTOM+2).name.equals(saved.getAbsolutePath()),"restored local resolves exact private file");
    }
    static void validation()throws Exception{
        check(apply(ROBOTO,REGULAR,null),"baseline");Map<String,Object> before=new HashMap<>(prefs.disk);int count=prefs.commits;
        check(!apply(-1,REGULAR,null)&&!apply(LAST_FAMILY+1,REGULAR,null)&&!apply(ROBOTO,BOLD+1,null),"invalid legacy inputs rejected");check(!apply(CUSTOM,REGULAR,null),"missing local slot rejected");
        var wrong=preparePreview();check(!apply(ROBOTO,REGULAR,wrong),"local preview not valid for builtin");wrong.discard();same(prefs.commits,count,"known validation rejection does not persist");same(prefs.disk,before,"known rejection preserves actual existing settings");
        same(applyChecked(-1,REGULAR,null),ApplyResult.REJECTED,"checked invalid family known rejection");same(applyChecked(CUSTOM,REGULAR,null),ApplyResult.REJECTED,"checked missing local known rejection");same(prefs.commits,count,"checked known rejection never persists");
        var first=preparePreview();check(apply(CUSTOM,REGULAR,first),"valid preview");before=new HashMap<>(prefs.disk);count=prefs.commits;File existing=localFile(CUSTOM);
        var second=preparePreview();check(!apply(CUSTOM,BOLD,second),"different preview cannot overwrite occupied local slot");same(prefs.commits,count,"occupied slot validation does not write");same(prefs.disk,before,"occupied slot remains unchanged");second.discard();check(existing.exists()&&files()==1,"rejected preview discarded, existing saved face retained");
        same(applyChecked(CUSTOM,BOLD,first),ApplyResult.APPLIED,"exact same saved preview may safely be retried without overwriting different slot");
        committed(CUSTOM,BOLD,"explicit same-preview retry");same(localFile(CUSTOM),existing,"retry retains original private backing identity");check(files()==1,"retry does not duplicate local file");
    }
    static void cachedMissing()throws Exception{
        var preview=preparePreview();check(apply(CUSTOM,REGULAR,preview),"first saved local font");File saved=localFile(CUSTOM);check(local(CUSTOM)!=null&&saved.isFile(),"saved face loaded");
        check(saved.delete(),"synthetic file removed after cached face was loaded");Map<String,Object> before=new HashMap<>(prefs.disk);int commits=prefs.commits;
        check(!apply(CUSTOM,BOLD,null),"cached face must not validate missing backing file when explicitly applying new weight");
        same(applyChecked(CUSTOM,BOLD,null),ApplyResult.REJECTED,"missing backing is known prewrite rejection, not uncertain persistence");
        same(prefs.commits,commits,"missing saved backing is a known no-write rejection");same(prefs.disk,before,"known missing backing never changes stored weights");
    }
    static void uncertainPreviewRetry()throws Exception{
        check(apply(ROBOTO,SEMIBOLD,null),"confirmed old selection");Map<String,Object> before=new HashMap<>(prefs.disk);
        var preview=preparePreview();prefs.failNextCommit=true;
        same(applyChecked(CUSTOM,BOLD,preview),ApplyResult.UNCONFIRMED,"commit false after memory change cannot promise durable preview");
        same(prefs.disk,before,"synthetic false commit leaves old disk untouched");same(selected(),CUSTOM,"active font cache follows observed in-memory family despite unconfirmed persistence");
        File backing=localFile(CUSTOM);check(backing!=null&&backing.isFile()&&local(CUSTOM).name.equals(backing.getAbsolutePath())&&local(CUSTOM)==preview.face,"observed selected local face corresponds to exact prepared preview identity and in-memory slot");
        check(backing.exists(),"uncertain preview remains available in the active font editor for explicit retry");
        same(applyChecked(CUSTOM,BOLD,preview),ApplyResult.APPLIED,"explicit retry same mapped preview now receives durable acknowledgement");
        committed(CUSTOM,BOLD,"retried local persistence");check(local(CUSTOM)==preview.face,"retry retains originally prepared face identity when backing digest agrees");same(localFile(CUSTOM),backing,"retry preserves exact mapped backing");same(files(),1,"no duplicate preview file on retry");
        preview.discard();check(backing.exists(),"confirmed backing remains referenced");
    }
    public static void main(String[] args)throws Exception{init(args[1]);switch(args[0]){case "builtins"->builtins();case "local-preview"->previewAndLocal();case "legacy-platform"->{android.os.Build.VERSION.SDK_INT=25;previewAndLocal();}case "classic"->classic();case "validation"->validation();case "cached-missing"->cachedMissing();case "preview-retry"->uncertainPreviewRetry();default->throw new AssertionError(args[0]);}}
}
