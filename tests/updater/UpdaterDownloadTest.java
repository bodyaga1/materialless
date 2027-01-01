import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;

public class UpdaterDownloadTest {
    static int bodySize = 3;
    static long declaredSize = 3;
    static String archivePackage = "materialless";
    static String archiveVersion = "1.9.2";
    static long archiveCode = 1348;
    static boolean betaAllowed = true;
    static long generation;
    static class Build { static class VERSION {static int SDK_INT=37;} static class VERSION_CODES {static final int P=28;} }
    record Signature(String certificate) {}
    static Signature[] archiveSigners={new Signature("stable")};
    static Signature[] installedSigners={new Signature("stable")};
    static class SigningInfo {
        Signature[] certs;
        SigningInfo(Signature[] certs){this.certs=certs;}
        Signature[] getApkContentsSigners(){return certs;}
    }
    static class PackageInfo {
        String packageName, versionName; long code;
        Signature[] signatures; SigningInfo signingInfo;
        PackageInfo(String p, String v, long c, Signature[] certs) {
            packageName=p;versionName=v;code=c;signatures=certs;
            signingInfo=certs==null?null:new SigningInfo(certs);
        }
    }
    static class PackageManager {
        static final int GET_SIGNING_CERTIFICATES=1, GET_SIGNATURES=2;
        PackageInfo getPackageArchiveInfo(String path,int flags) {
            if(flags!=(Build.VERSION.SDK_INT>=28?GET_SIGNING_CERTIFICATES:GET_SIGNATURES))throw new AssertionError("Wrong APK certificate query");
            return new PackageInfo(archivePackage, archiveVersion, archiveCode, archiveSigners);
        }
        PackageInfo getPackageInfo(String p,int flags) {
            return new PackageInfo(p,"1.9.2",1348,installedSigners);
        }
    }
    static class PackageInfoCompat {static long getLongVersionCode(PackageInfo i) {return i.code;}}
    private record ChannelSelection(boolean beta, long generation) {}
    static ChannelSelection channelSelection(){return new ChannelSelection(betaAllowed,generation);}
    static boolean isBetaVersion(String value){return value != null && value.contains("-beta.");}
    static Long apkBuildCode(String name){return null;}
    static class Activity {
        final File cache;
        Activity(File cache) { this.cache = cache; }
        File getCacheDir() { return cache; }
        PackageManager getPackageManager(){return new PackageManager();}
        String getPackageName(){return "materialless";}
    }
    static class Release { String apkName = "update.apk", apkUrl = "https://example.test/update.apk"; long apkSize = 3, channelGeneration = generation; boolean beta; }
    interface DownloadListener { void onProgress(long done, long total); void onFinished(boolean ok, boolean canceled); }
    static class Request {
        static class Builder {
            Builder url(String url) {
                if (url == null || !url.startsWith("https://")) throw new IllegalArgumentException("Invalid update URL");
                return this;
            }
            Builder header(String key, String value) { return this; }
            Request build() { return new Request(); }
        }
    }
    static class ResponseBody {
        long contentLength() { return declaredSize; }
        InputStream byteStream() { return new ByteArrayInputStream(new byte[bodySize]); }
    }
    static class Response implements AutoCloseable {
        ResponseBody body() { return new ResponseBody(); }
        boolean isSuccessful() { return true; }
        int code() { return 200; }
        public void close() {}
    }
    static class Call {
        volatile boolean canceled;
        Response execute() { return new Response(); }
        boolean isCanceled() { return canceled; }
        void cancel() { canceled = true; }
    }
    static class Client { Call newCall(Request request) { return new Call(); } }
    static Client client() { return new Client(); }
    static class AndroidUtilities {
        static final BlockingQueue<Runnable> callbacks = new LinkedBlockingQueue<>();
        static void runOnUIThread(Runnable action) { callbacks.add(action); }
    }
    static class LocaleController { static String getString(int id) { return "download failed"; } }
    static class R { static class string { static int OEUpdateDownloadFailed; } }
    static class FileLog { static void e(String text, Throwable error) {} }
    static volatile Call download;
    static long downloadDone, downloadTotal;
    static int installed;
    static void notifyChanged() {}
    static void bulletin(String text, boolean error) {}
    static File extractApk(File zip, File dir) { return zip; }
    static boolean install(Activity activity, File apk) { installed++; return true; }

    // PRODUCTION_DOWNLOAD

    static class Listener implements DownloadListener {
        boolean finished, success, canceled;
        public void onProgress(long done, long total) {}
        public void onFinished(boolean success, boolean canceled) {
            this.finished = true;
            this.success = success;
            this.canceled = canceled;
        }
    }

    static void check(boolean cancelAtCompletion) throws Exception {
        File cache = Files.createTempDirectory("updater-download-").toFile();
        installed = 0;
        Listener listener = new Listener();
        try {
            download(new Activity(cache), new Release(), listener);
            Runnable progress = AndroidUtilities.callbacks.poll(5, TimeUnit.SECONDS);
            Runnable completion = AndroidUtilities.callbacks.poll(5, TimeUnit.SECONDS);
            if (progress == null || completion == null) throw new AssertionError("Download callback missing");
            progress.run();
            if (cancelAtCompletion) download.cancel();
            completion.run();
            if (!listener.finished) throw new AssertionError("Listener was not notified");
            if (cancelAtCompletion) {
                if (installed != 0 || listener.success || !listener.canceled)
                    throw new AssertionError("Canceled download must not open the APK installer");
                if (new File(cache, "updates/update.apk").exists()) throw new AssertionError("Canceled APK left in cache");
            } else if (installed != 1 || !listener.success || listener.canceled) {
                throw new AssertionError("Successful download was not installed exactly once");
            }
            if (download != null) throw new AssertionError("Download remains busy after completion");
        } finally {
            new File(cache, "updates/update.apk").delete();
            new File(cache, "updates").delete();
            cache.delete();
        }
    }

    static void rejectIncomplete(int received, long declared) throws Exception {
        File cache = Files.createTempDirectory("updater-incomplete-").toFile();
        bodySize=received;declaredSize=declared;installed=0;
        Listener listener=new Listener();
        try {
            download(new Activity(cache),new Release(),listener);
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
            while(!listener.finished&&System.nanoTime()<deadline){
                Runnable callback=AndroidUtilities.callbacks.poll(1,TimeUnit.SECONDS);
                if(callback!=null)callback.run();
            }
            if(!listener.finished)throw new AssertionError("Incomplete download callback missing");
            if(listener.success||installed!=0)throw new AssertionError("Incomplete APK opened the installer: "+received+"/"+declared);
            if(new File(cache,"updates/update.apk").exists())throw new AssertionError("Incomplete APK left in cache");
            if(download!=null)throw new AssertionError("Incomplete download remains busy");
        } finally {
            bodySize=3;declaredSize=3;
            new File(cache,"updates/update.apk").delete();new File(cache,"updates").delete();cache.delete();
        }
    }

    static void rejectArchiveOrStale(boolean stale, boolean wrongPackage, boolean lowerCode, boolean betaArchive) throws Exception {
        File cache = Files.createTempDirectory("updater-validation-").toFile();
        Listener listener = new Listener();
        installed = 0;
        archivePackage = wrongPackage ? "other.package" : "materialless";
        archiveCode = lowerCode ? 1347 : 1348;
        archiveVersion = betaArchive ? "1.9.3-beta.1" : "1.9.2";
        try {
            Release release = new Release();
            release.beta = stale;
            download(new Activity(cache), release, listener);
            Runnable progress = AndroidUtilities.callbacks.poll(5, TimeUnit.SECONDS);
            Runnable completion = AndroidUtilities.callbacks.poll(5, TimeUnit.SECONDS);
            if (progress == null || completion == null) throw new AssertionError("Missing validation callback");
            progress.run();
            if (stale || betaArchive) { betaAllowed = false; generation++; }
            completion.run();
            if (!listener.finished || listener.success || installed != 0) throw new AssertionError("Incompatible or superseded APK opened installer");
            if (new File(cache,"updates/update.apk").exists()) throw new AssertionError("Rejected APK remains cached");
        } finally {
            betaAllowed = true;
            archivePackage = "materialless";
            archiveVersion = "1.9.2";
            archiveCode = 1348;
            new File(cache,"updates/update.apk").delete();
            new File(cache,"updates").delete();
            cache.delete();
        }
    }

    static void rejectSecondDownload() throws Exception {
        File cache = Files.createTempDirectory("updater-busy-").toFile();
        Listener first = new Listener(), second = new Listener();
        installed = 0;
        try {
            Activity activity = new Activity(cache);
            download(activity, new Release(), first);
            Call owningCall = download;
            download(activity, new Release(), second);
            if (!second.finished || second.success || second.canceled || download != owningCall) {
                throw new AssertionError("Rejected second download never leaves its busy UI state");
            }
            Runnable progress = AndroidUtilities.callbacks.poll(5, TimeUnit.SECONDS);
            Runnable completion = AndroidUtilities.callbacks.poll(5, TimeUnit.SECONDS);
            if (progress == null || completion == null) throw new AssertionError("Owning download callback missing");
            progress.run();completion.run();
            if (!first.finished || !first.success || installed != 1 || download != null) {
                throw new AssertionError("Rejecting a second request disturbed the active download");
            }
        } finally {
            new File(cache,"updates/update.apk").delete();new File(cache,"updates").delete();cache.delete();
        }
    }

    static void rejectInvalidUrl() throws Exception {
        File cache = Files.createTempDirectory("updater-invalid-url-").toFile();
        Listener listener = new Listener();
        installed = 0;
        File previous = new File(cache,"updates/previous.apk");
        previous.getParentFile().mkdir();
        Files.writeString(previous.toPath(), "previous verified file");
        try {
            Release malformed = new Release();
            malformed.apkUrl = "";
            download(new Activity(cache), malformed, listener);
            if (!listener.finished || listener.success || listener.canceled || download != null || installed != 0) {
                throw new AssertionError("Invalid asset URL was not reported as a failed download");
            }
            if (!previous.exists()) throw new AssertionError("Invalid URL erased a previously downloaded APK");
        } finally {
            previous.delete();previous.getParentFile().delete();cache.delete();
        }
    }

    public static void main(String[] args) throws Exception {
        rejectInvalidUrl();
        rejectSecondDownload();
        check(true);
        check(false);
        rejectArchiveOrStale(false, true, false, false);
        rejectArchiveOrStale(false, false, true, false);
        rejectArchiveOrStale(true, false, false, false);
        rejectArchiveOrStale(false, false, false, true);
        Release stale = new Release(); stale.beta = true;
        betaAllowed = false; generation++;
        Listener rejected = new Listener();
        File cache = Files.createTempDirectory("updater-stale-start-").toFile();
        try {
            download(new Activity(cache), stale, rejected);
            if (!rejected.finished || rejected.success || download != null) throw new AssertionError("Stale Beta download started");
        } finally { betaAllowed = true; cache.delete(); }
        rejectIncomplete(0,3);
        rejectIncomplete(2,3);
        rejectIncomplete(2,2);
        rejectIncomplete(4,4);
        rejectIncomplete(2,-1);
        rejectIncomplete(3,Long.MAX_VALUE);
        for (int sdk : new int[]{24,28,37}) {
            Build.VERSION.SDK_INT=sdk;
            archiveSigners=new Signature[]{new Signature("foreign")};
            rejectArchiveOrStale(false,false,false,false);
            archiveSigners=null;
            rejectArchiveOrStale(false,false,false,false);
            archiveSigners=new Signature[]{new Signature("stable")};
            check(false);
        }
        installedSigners=new Signature[]{new Signature("stable"),new Signature("second")};
        archiveSigners=new Signature[]{new Signature("second"),new Signature("stable")};
        check(false);
        archiveSigners=new Signature[]{new Signature("stable")};
        rejectArchiveOrStale(false,false,false,false);
        System.out.println("Download cancellation: all checks passed");
    }
}
