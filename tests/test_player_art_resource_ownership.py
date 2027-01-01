"""Exercise the production bitmap sampling, callback fan-out and blur ownership."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

JAVA=Path(__file__).resolve().parents[1]/'TMessagesProj/src/main/java/app/exteraless/player'


@pytest.fixture(scope='module')
def compiled(tmp_path_factory):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    colors=(JAVA/'PlayerColors.java').read_text(encoding='utf-8')
    art=(JAVA/'PlayerArt.java').read_text(encoding='utf-8')
    sheet=(JAVA/'PlayerSheet.java').read_text(encoding='utf-8')
    fields=art[art.index('private static final LruCache<String, Integer> seeds'):art.index('    private PlayerArt()')]
    art_methods=java_block(art,'public static void requestSeed(')
    if 'private static void notifySeed(' in art:
        art_methods+='\n'+java_block(art,'private static void notifySeed(')
    backdrop=java_block(sheet,'private void updateBackdrop()')
    if 'private void clearBackdrop()' in sheet:
        backdrop+='\n'+java_block(sheet,'private void clearBackdrop()')
    backdrop+='\n'+java_block(sheet,'private void dropBackdrop()')
    backdropSource='java.lang.ref.WeakReference<Bitmap> backdropSource, backdropPendingSource; String backdropPendingKey; int backdropGeneration; boolean detached;'
    stub=r'''
import java.util.*;
import java.lang.ref.WeakReference;
class Bitmap {
    enum Config{HARDWARE,ARGB_8888}
    static ArrayList<Bitmap> allocated=new ArrayList<>();
    static boolean failScale,failMutableCopy;
    final int width,height;final Config config;final boolean mutable;
    boolean recycled;
    Bitmap(int w,int h,Config c,boolean m){width=w;height=h;config=c;mutable=m;allocated.add(this);}
    boolean isRecycled(){return recycled;}boolean isMutable(){return mutable;}
    Config getConfig(){return config;}
    int getWidth(){if(recycled)throw new IllegalStateException("recycled");return width;}
    int getHeight(){if(recycled)throw new IllegalStateException("recycled");return height;}
    Bitmap copy(Config c,boolean m){if(m&&failMutableCopy)throw new IllegalStateException("copy failed");return new Bitmap(width,height,c,m);}
    static Bitmap createScaledBitmap(Bitmap b,int w,int h,boolean filter){
        if(failScale)throw new IllegalStateException("scale failed");
        return b.width==w&&b.height==h?b:new Bitmap(w,h,Config.ARGB_8888,false);
    }
    void recycle(){if(recycled)throw new AssertionError("double recycle");recycled=true;}
}
class Build {static class VERSION {static int SDK_INT=37;}}
class PlayerColors {
'''+java_block(colors,'public static Bitmap sample(')+r'''
    static Bitmap lastSeedSample;
    static int seedFromSample(Bitmap sample,int fallback){if(sample.isRecycled())throw new AssertionError("sample recycled before processing");lastSeedSample=sample;return 123;}
}
class LruCache<K,V> extends HashMap<K,V>{LruCache(int size){}}
class MessageObject {final String id;Bitmap cover;MessageObject(String key){id=key;}}
class FileLog {static int errorCount;static void e(Throwable error){errorCount++;}}
class Utilities {
    static class Queue {List<Runnable> jobs=new ArrayList<>();void postRunnable(Runnable task){jobs.add(task);}}
    static Queue globalQueue=new Queue();
    static void stackBlurBitmap(Bitmap bitmap,int radius){if(bitmap.recycled||!bitmap.mutable)throw new AssertionError("invalid blur input");}
}
class AndroidUtilities {static List<Runnable> ui=new ArrayList<>();static void runOnUIThread(Runnable task){ui.add(task);}}
class PlayerArt {
    interface SeedCallback {void onSeed(int seed);}
    static String key(MessageObject message){return message.id;}
    static Bitmap fileCover(MessageObject message){return message.cover;}
'''+fields+'\n'+art_methods+r'''
}
class TextUtils {static boolean equals(CharSequence a,CharSequence b){return Objects.equals(a,b);}}
class PlayerStyle {static int COVER_FULL=3,BACKGROUND_BLUR=2;static int mode=2;static int background(){return mode;}}
class ImageReceiver {boolean hasBitmapImage(){return false;}Bitmap getBitmap(){return null;}}
class Cover {ImageReceiver getImageReceiver(){return new ImageReceiver();}}
class View {int invalidates;void invalidate(){invalidates++;}}
public class PlayerArtProbe {
    int coverStyle=0;MessageObject current;String currentKey,backdropKey;Bitmap backdrop;
    Cover cover=new Cover();View layout=new View();
'''+backdropSource+'\n'+backdrop+r'''
    static void flush(){while(!Utilities.globalQueue.jobs.isEmpty())Utilities.globalQueue.jobs.remove(0).run();while(!AndroidUtilities.ui.isEmpty())AndroidUtilities.ui.remove(0).run();}
    static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);}
    public static void main(String[] args){
        switch(args[0]){
        case "hardware-large": {
            Bitmap source=new Bitmap(1500,1000,Bitmap.Config.HARDWARE,false);
            Bitmap sample=PlayerColors.sample(source);
            check(sample!=null&&sample!=source&&sample.width==112,"bad sampled output");
            check(!source.recycled&&!sample.recycled,"caller or result recycled");
            for(Bitmap b:Bitmap.allocated)if(b!=source&&b!=sample)check(b.recycled,"large hardware intermediate retained");
            break;}
        case "hardware-small": {
            Bitmap source=new Bitmap(100,50,Bitmap.Config.HARDWARE,false);
            Bitmap sample=PlayerColors.sample(source);
            check(sample!=null&&sample!=source&&sample.config==Bitmap.Config.ARGB_8888,"software sample required");
            check(Bitmap.allocated.size()==2,"small hardware sample copied twice");
            check(!source.recycled&&!sample.recycled,"caller or result recycled");
            break;}
        case "scale-error": {
            Bitmap source=new Bitmap(1500,1000,Bitmap.Config.HARDWARE,false);Bitmap.failScale=true;
            check(PlayerColors.sample(source)==null,"failed scale escaped as valid sample");
            check(!source.recycled,"borrowed source recycled on failure");
            for(Bitmap b:Bitmap.allocated)if(b!=source)check(b.recycled,"failed scale retained hardware intermediate");
            break;}
        case "software-small": {
            Bitmap source=new Bitmap(112,60,Bitmap.Config.ARGB_8888,true);
            Bitmap sample=PlayerColors.sample(source);
            check(sample!=null&&sample!=source&&!sample.recycled&&!source.recycled,"caller ownership changed");break;}
        case "quantize-cleanup": {
            MessageObject mo=new MessageObject("a");Bitmap source=new Bitmap(256,128,Bitmap.Config.ARGB_8888,false);int[] hits={0};
            PlayerArt.requestSeed(mo,source,5,seed->{check(seed==123,"seed changed");hits[0]++;});
            Utilities.globalQueue.jobs.remove(0).run();
            check(PlayerColors.lastSeedSample!=null&&PlayerColors.lastSeedSample.recycled,"quantization sample not released");
            check(!source.recycled,"borrowed cover recycled");AndroidUtilities.ui.remove(0).run();check(hits[0]==1,"callback lost");break;}
        case "callback-failure": {
            MessageObject mo=new MessageObject("a");Bitmap source=new Bitmap(256,128,Bitmap.Config.ARGB_8888,false);int[] hits={0};
            PlayerArt.requestSeed(mo,source,5,seed->{check(seed==123,"seed changed");hits[0]++;});
            PlayerArt.requestSeed(mo,source,5,seed->{throw new IllegalStateException("view failed");});
            check(Utilities.globalQueue.jobs.size()==1,"duplicate quantization work");
            Utilities.globalQueue.jobs.remove(0).run();AndroidUtilities.ui.remove(0).run();
            check(hits[0]==1&&FileLog.errorCount==1,"one failed callback stranded another view");
            PlayerArt.requestSeed(mo,source,5,seed->{throw new IllegalStateException("cached view failed");});
            check(FileLog.errorCount==2,"cached callback not isolated");
            check(Utilities.globalQueue.jobs.isEmpty(),"cached result scheduled new work");break;}
        case "backdrop-rebind": {
            PlayerArtProbe p=new PlayerArtProbe();p.current=new MessageObject("a");p.currentKey="a";
            Bitmap first=new Bitmap(300,300,Bitmap.Config.ARGB_8888,false);p.current.cover=first;
            p.updateBackdrop();flush();Bitmap old=p.backdrop;check(old!=null,"initial backdrop missing");
            p.updateBackdrop();check(Utilities.globalQueue.jobs.isEmpty(),"duplicate blur job");check(p.backdrop==old,"same bitmap regenerated backdrop");
            Bitmap second=new Bitmap(300,300,Bitmap.Config.ARGB_8888,false);p.current.cover=second;
            p.updateBackdrop();flush();check(old.recycled,"previous owned backdrop not released");check(p.backdrop!=old&&p.backdrop!=null,"same-size replacement cover stale backdrop");
            check(!first.recycled&&!second.recycled,"borrowed artwork recycled");break;}
        case "backdrop-copy-error": {
            PlayerArtProbe p=new PlayerArtProbe();p.current=new MessageObject("a");p.currentKey="a";
            Bitmap first=new Bitmap(300,300,Bitmap.Config.ARGB_8888,false);p.current.cover=first;p.updateBackdrop();flush();Bitmap old=p.backdrop;
            p.currentKey="b";Bitmap second=new Bitmap(300,300,Bitmap.Config.ARGB_8888,false);p.current.cover=second;Bitmap.failMutableCopy=true;
            p.updateBackdrop();flush();check(p.backdrop==null,"failed new cover retained previous track image");
            check(!first.recycled&&!second.recycled,"borrowed cover recycled");
            check(Bitmap.allocated.get(Bitmap.allocated.size()-1).recycled,"unused sampled copy retained");break;}
        case "stale-backdrop": {
            PlayerArtProbe p=new PlayerArtProbe();p.current=new MessageObject("a");p.currentKey="a";
            Bitmap first=new Bitmap(300,300,Bitmap.Config.ARGB_8888,false);p.current.cover=first;
            p.updateBackdrop();
            p.currentKey="b";p.current.cover=new Bitmap(300,300,Bitmap.Config.ARGB_8888,false);
            p.updateBackdrop();check(Utilities.globalQueue.jobs.size()==2,"missing replacement request");
            Utilities.globalQueue.jobs.remove(1).run();AndroidUtilities.ui.remove(0).run();
            Bitmap latest=p.backdrop;check(latest!=null,"latest result not displayed");
            Utilities.globalQueue.jobs.remove(0).run();AndroidUtilities.ui.remove(0).run();
            check(p.backdrop==latest&&!latest.recycled,"obsolete blur replaced current artwork");
            p.clearBackdrop();check(latest.recycled,"owned bitmap remained after close");
            break;}
        default:throw new AssertionError();
        }
    }
}
'''
    output=tmp_path_factory.mktemp('player-art-ownership')
    p=output/'PlayerArtProbe.java';p.write_text(stub,encoding='utf-8')
    subprocess.run(['javac','-encoding','UTF-8','-d',str(output),str(p)],check=True)
    return output


@pytest.mark.parametrize('scenario',['hardware-large','hardware-small','scale-error','software-small','quantize-cleanup','callback-failure','backdrop-rebind','backdrop-copy-error','stale-backdrop'])
def test_owned_player_bitmaps(compiled,scenario):
    subprocess.run(['java','-cp',str(compiled),'PlayerArtProbe',scenario],check=True)
