"""Run the production external-media cache builder against synthetic I/O outcomes."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/app/exteraless/chats'


@pytest.fixture(scope='module')
def compiled(tmp_path_factory):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    source=(JAVA/'AttachMediaPicker.java').read_text(encoding='utf-8')
    methods='\n'.join(java_block(source,sig) for sig in (
        'private static MediaController.PhotoEntry buildEntry(',
        'private static MediaController.PhotoEntry buildPhotoEntry(',
        'private static MediaController.PhotoEntry buildVideoEntry('))
    stub=r'''
import java.io.*;
import java.nio.file.*;
class Uri {final File source; Uri(File f){source=f;}}
class ApplicationLoader {
    static ApplicationLoader applicationContext=new ApplicationLoader();
    ApplicationLoader getContentResolver(){return this;}
    String getType(Uri uri){return MediaCacheProbe.mode.equals("orientation-error")?"image/jpeg":"video/mp4";}
}
class MediaController {
    static File copy;
    static String copyFileToCache(Uri uri,String ext,long limit){
        try {
            copy=File.createTempFile("copy-","."+ext,MediaCacheProbe.dir);
            Files.copy(uri.source.toPath(),copy.toPath(),StandardCopyOption.REPLACE_EXISTING);
            return copy.getAbsolutePath();
        }catch(IOException e){throw new RuntimeException(e);}
    }
    static class PhotoEntry {
        final String path;String thumbPath;boolean canDeleteAfter;int duration,width,height;
        PhotoEntry(int bucket,int id,long date,String path,int o,boolean video,int width,int height,long size){this.path=path;this.width=width;this.height=height;}
        PhotoEntry setOrientation(Pair<Integer,Integer> pair){return this;}
    }
}
class Pair<A,B> {A first;B second;Pair(A a,B b){first=a;second=b;}}
class AndroidUtilities {
    static Pair<Integer,Integer> getImageOrientation(String path){if(MediaCacheProbe.mode.equals("orientation-error"))throw new IllegalStateException("orientation");return new Pair<>(0,0);}
}
class BitmapFactory {
    static class Options {boolean inJustDecodeBounds;int outWidth=64,outHeight=32;}
    static void decodeFile(String path,Options options){}
}
class MediaStore {static class Video {static class Thumbnails {static int MINI_KIND=1;}}}
class MediaMetadataRetriever {
    static int METADATA_KEY_DURATION=1,releases;
    void setDataSource(String path){}
    String extractMetadata(int key){return "1250";}
    void release(){releases++;}
}
class Bitmap {
    enum CompressFormat{JPEG}
    boolean recycled;
    boolean isRecycled(){return recycled;}
    int getWidth(){if(recycled)throw new AssertionError("use after recycle");return 512;}
    int getHeight(){if(recycled)throw new AssertionError("use after recycle");return 288;}
    void recycle(){if(recycled)throw new AssertionError("double recycle");recycled=true;}
    boolean compress(CompressFormat format,int quality,OutputStream output)throws IOException{
        output.write(123);
        if(MediaCacheProbe.mode.equals("compress-error"))throw new IOException("disk");
        return !MediaCacheProbe.mode.equals("compress-false");
    }
}
class SendMessagesHelper {
    static Bitmap result;
    static Bitmap createVideoThumbnail(String path,int kind){
        if(MediaCacheProbe.mode.equals("missing-thumb"))return null;
        if(MediaCacheProbe.mode.equals("thumbnail-error"))throw new IllegalStateException("decoder");
        return result=new Bitmap();
    }
}
class FileLoader {
    static long DEFAULT_MAX_FILE_SIZE=1000000;static int MEDIA_DIR_CACHE=4;
    static File getDirectory(int type){return MediaCacheProbe.dir;}
}
class FileLog {static void e(Throwable error){}}
class SharedConfig {static int getLastLocalId(){return -9;}static void saveConfig(){}}
public class MediaCacheProbe {
    static String mode;static File dir;
'''
    probe=r'''
    static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception{
        mode=args[0];dir=Files.createTempDirectory("media-cache-probe").toFile();
        File original=new File(dir,"original.source"),thumb=new File(dir,Integer.MIN_VALUE+"_-9.jpg");
        byte[] source={89,11,42};Files.write(original.toPath(),source);
        MediaController.PhotoEntry entry=null;Throwable failure=null;
        try {
            try{entry=buildEntry(new Uri(original));}catch(RuntimeException e){failure=e;}
            check(original.exists()&&java.util.Arrays.equals(source,Files.readAllBytes(original.toPath())),"user's original changed");
            switch(mode){
                case "missing-thumb":
                    check(entry==null&&failure==null,"unsupported video became accepted");
                    check(!MediaController.copy.exists(),"unusable video leaked cache copy");break;
                case "thumbnail-error": case "orientation-error":
                    check(entry==null&&failure!=null,"builder error not propagated");
                    check(!MediaController.copy.exists(),"failed builder leaked cache copy");break;
                case "success": case "compress-error": case "compress-false":
                    check(entry!=null&&failure==null&&entry.canDeleteAfter,"usable video lost");
                    check(new File(entry.path).exists()&&entry.path.equals(MediaController.copy.getAbsolutePath()),"accepted cache file disappeared");
                    check(entry.width==512&&entry.height==288&&entry.duration==2,"metadata changed");
                    check(SendMessagesHelper.result.recycled,"temporary video thumbnail not released");
                    if(mode.equals("success"))check(entry.thumbPath!=null&&thumb.isFile()&&thumb.length()>0,"valid cached thumbnail unavailable");
                    else check(entry.thumbPath==null&&!thumb.exists(),"failed JPEG retained a bogus path or partial file");
                    break;
                default:throw new AssertionError();
            }
            check(MediaMetadataRetriever.releases==(mode.equals("orientation-error")?0:1),"metadata retriever leak");
        }finally{for(File f:dir.listFiles())f.delete();dir.delete();}
    }
}
'''
    output=tmp_path_factory.mktemp('media-cache-ownership')
    p=output/'MediaCacheProbe.java';p.write_text(stub+methods+probe,encoding='utf-8')
    subprocess.run(['javac','-encoding','UTF-8','-d',str(output),str(p)],check=True)
    return output


@pytest.mark.parametrize('scenario',['missing-thumb','thumbnail-error','orientation-error','success','compress-error','compress-false'])
def test_owned_ingress_cache(compiled,scenario):
    subprocess.run(['java','-cp',str(compiled),'MediaCacheProbe',scenario],check=True)
