import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Force a reload exactly between decoding an icon and publishing its result. */
public class IconReloadTest {
    static class Queue extends ArrayDeque<Runnable>{
        void postRunnable(Runnable runnable){add(runnable);}
        void drain(){int limit=10;while(!isEmpty()){assert --limit>0;remove().run();}}
    }
    static class Utilities {static Queue globalQueue=new Queue();}
    static class AndroidUtilities {static AndroidUtilities displayMetrics=new AndroidUtilities();int densityDpi=420;}
    static class FileLog {static void e(String msg,Throwable t){throw new AssertionError(msg,t);}}
    static class Resources {static class Theme{}}
    static class IconsResources extends Resources {}
    static class ApplicationLoader {
        static ApplicationLoader applicationContext=new ApplicationLoader();
        Resources getResources(){return new IconsResources();}
    }
    static class Bitmap {String name;Bitmap(String n){name=n;}boolean isRecycled(){return false;}}
    static class Drawable {String name;}
    static class BitmapDrawable extends Drawable {BitmapDrawable(Resources r,Bitmap b){name=b.name;}}
    static class Cache extends HashMap<Long,Bitmap> {void evictAll(){clear();}}
    static class IconPack {
        String name;IconPack(String n){name=n;}
        Map<String,String> getIcons(){return Map.of("ic_ab_back",name);}
    }
    static class IconPacksConfig {
        static String current="first";
        static void loadConfig(boolean force){}
        static boolean enabled(){return current!=null;}
        static List<String> getActivePackIds(){return List.of(current);}
    }
    static class IconPackStorage {
        static Runnable duringLookup;
        static IconPack findPackById(String id){
            if(duringLookup!=null){Runnable action=duringLookup;duringLookup=null;action.run();}
            return new IconPack(id);
        }
        static File resolveIconFile(IconPack pack,String name){return new File(name);}
    }
    final Cache resolvedCache=new Cache();
    final Map<String,IconPack> iconOwnerMap=new ConcurrentHashMap<>();
    final Set<Integer> missing=ConcurrentHashMap.newKeySet();
    final List<IconPack> activePacks=new CopyOnWriteArrayList<>();
    boolean isBlacklisted(String s){return false;}
    int getResourceId(String s){return 7;}
    String getResourceName(IconsResources r,int id){return "ic_ab_back";}
    int decodes;
    Runnable duringDecode;
    boolean fail;
    Bitmap createBitmapFromFile(IconsResources r,String path,int id,int dpi,Resources.Theme t){
        decodes++;
        if(duringDecode!=null){
            Runnable step=duringDecode;duringDecode=null;step.run();
            if(fail)return null;
        }
        return new Bitmap(new File(path).getName());
    }
    // CACHE
    Drawable resolve(){return getUserPackDrawable(new IconsResources(),7,420,null);}
    void switchPack(String id){IconPacksConfig.current=id;reloadInternal();}
    void run(String scenario){
        ensureInitialized();
        switch(scenario){
            case "prewarm" -> {
                duringDecode=()->switchPack("second");
                assert Utilities.globalQueue.isEmpty():"prewarm must not occupy the global queue";
                getPrewarmQueue().drain();
                assert resolvedCache.size()==1&&resolve().name.equals("second"):"old prewarm replaced the selected pack";
            }
            case "miss", "decode" -> {
                fail=scenario.equals("miss");duringDecode=()->switchPack("second");
                Drawable first=resolve();
                assert first==null||first.name.equals("second"):"obsolete icon returned";
                Drawable current=resolve();assert current!=null&&current.name.equals("second"):"obsolete miss masked new icon";
            }
            case "disable" -> {
                duringDecode=()->switchPack(null);getPrewarmQueue().drain();
                assert resolvedCache.isEmpty()&&resolve()==null:"cache repopulated after disable";
            }
            case "settings" -> {
                assert resolve().name.equals("first");
                IconPacksConfig.current=null;reload();
                assert resolve()==null:"still active until queue drained";
                Utilities.globalQueue.drain();getPrewarmQueue().drain();assert resolvedCache.isEmpty()&&resolve()==null;
            }
            case "metadata" -> {
                IconPackStorage.duringLookup=()->switchPack("latest");switchPack("intermediate");
                Utilities.globalQueue.drain();getPrewarmQueue().drain();assert resolve().name.equals("latest"):"late metadata took priority";
            }
            case "repeated" -> {
                for(int i=0;i<10;i++)launchPrewarm();getPrewarmQueue().drain();
                assert decodes==1&&resolve().name.equals("first")&&decodes==1;
                invalidateIconCaches(7);resolve();assert decodes==2;
            }
            default -> throw new AssertionError(scenario);
        }
    }
    public static void main(String[] args){new IconReloadTest().run(args[0]);}
}
