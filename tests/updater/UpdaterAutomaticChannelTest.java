import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.Map;
import java.util.Locale;
import java.util.TimeZone;
import java.text.SimpleDateFormat;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.HashMap;

/** Actual updater automatic/manual check methods with fake network and controllable UI delivery. */
public class UpdaterAutomaticChannelTest {
    private static final String KEY_LAST_CHECK="last",KEY_AUTO_HOURS="hours",KEY_BETA_UPDATES="beta",KEY_SKIPPED="skip";
    private static final int DEFAULT_AUTO_HOURS=6;
    private static volatile boolean checking,availableChecked,lastFailed;
    private static volatile long availableAt;
    private static volatile Release available;
    private static volatile String problem;
    private static final Prefs settings=new Prefs();
    private static final LinkedBlockingQueue<Runnable> ui=new LinkedBlockingQueue<>();
    private static final LinkedBlockingQueue<Boolean> requests=new LinkedBlockingQueue<>();
    private static final AtomicInteger offers=new AtomicInteger(), notes=new AtomicInteger();
    private static int completions,bulletins;
    private static Runnable listener;
    private static volatile boolean failLookup;
    private static volatile java.util.concurrent.CountDownLatch lookupHeld;
    private static final LinkedBlockingQueue<String> versionRequests=new LinkedBlockingQueue<>();
    private static volatile java.util.concurrent.CountDownLatch compareHeld;
    private static final String API="fake://github";
    // PRODUCTION_VERSION
    // PRODUCTION_FIELDS
    // PRODUCTION_METHODS

    static class NaConfig {
        static final NaConfig INSTANCE=new NaConfig();
        final Config config=new Config();
        Config getAutoUpdateChannel(){return config;}
        static class Config { volatile int n=1; int Int(){return n;} void setConfigInt(int c){n=c;} }
    }
    static class UpdateHelper { static final int UPDATE_OFF=0,UPDATE_CHANNEL_RELEASE=1; }
    static class Prefs {
        final Map<String,Object> map=new HashMap<>();
        synchronized int getInt(String k,int d){return (Integer)map.getOrDefault(k,d);}
        synchronized boolean getBoolean(String k,boolean d){return (Boolean)map.getOrDefault(k,d);}
        synchronized long getLong(String k,long d){return (Long)map.getOrDefault(k,d);}
        synchronized String getString(String k,String d){return (String)map.getOrDefault(k,d);}
        Prefs edit(){return this;}
        synchronized Prefs putInt(String k,int v){map.put(k,v);return this;}
        synchronized Prefs putLong(String k,long v){map.put(k,v);return this;}
        synchronized Prefs putBoolean(String k,boolean v){map.put(k,v);return this;}
        void apply(){}
    }
    static Prefs prefs(){return settings;}
    static boolean isDownloading(){return false;}
    static void notifyChanged(){Runnable r=listener;if(r!=null)r.run();}
    static class TextUtils {
        static boolean equals(CharSequence a,CharSequence b){return java.util.Objects.equals(a,b);}
        static boolean isEmpty(CharSequence c){return c==null||c.length()==0;}
    }
    static class BuildConfig {static String BUILD_COMMIT_ID="installed";static long BUILD_TIMESTAMP=1;static int VERSION_CODE=1347;}
    static class BuildVars {static String BUILD_VERSION_STRING="1.8.0";}
    static class Uri {static String encode(String text){return text;}}
    static class JSONObject {
        int optInt(String key,int fallback){return fallback;}
        String optString(String key){return "2026-01-01T00:00:00Z";}
    }
    static JSONObject getJson(String url) throws Exception {
        versionRequests.add(url);
        if(url.contains("/compare/")) {
            java.util.concurrent.CountDownLatch hold=compareHeld;
            if(hold!=null)expect(hold.await(3,TimeUnit.SECONDS),"compare gate did not release");
            return null; // GitHub compare 404, the release timestamp can be queried next.
        }
        expect(url.contains("/releases/tags/"),"unexpected version request");
        return new JSONObject();
    }
    static class R { static class string {static final int OEUpdateCheckFailed=1,YourVersionIsLatestNax=2;} }
    static class LocaleController { static String getString(int n){return ""+n;} }
    static void bulletin(String text,boolean error){bulletins++;}
    static void show(Release release){offers.incrementAndGet();}
    static class Release {
        final boolean beta;
        final String tag,name="",apkName;
        long channelGeneration;
        Release(boolean beta){
            this.beta=beta;
            tag=beta?"1.9.2-beta.3":"1.9.2-v2";
            apkName=beta?"materialless-v1.9.2-beta.3-abcdef0-1348.apk":"materialless-v1.9.2-fedcba0-1347.apk";
        }
    }
    static class FileLog {static void e(String s,Exception e){}}
    static class AndroidUtilities {static void runOnUIThread(Runnable r){ui.add(r);}}
    interface CheckCallback {void onChecked(Release release,Boolean newer,boolean failed);}
    interface DetailedCheckCallback {void onChecked(Release release,Boolean newer,boolean failed,String reason,boolean stale);}
    record Lookup(Release release,String problem){}
    static Lookup latest(boolean beta, AutomaticCheck automatic) throws Exception {
        requests.add(beta);
        java.util.concurrent.CountDownLatch hold=lookupHeld;
        if(hold!=null)expect(hold.await(3,TimeUnit.SECONDS),"network gate did not release");
        if(failLookup)throw new IllegalStateException("offline");
        return new Lookup(new Release(beta),null);
    }

    static void loadChangelog(Release release,AutomaticCheck automatic){notes.incrementAndGet();}
    static Runnable response() throws Exception {
        Runnable r=ui.poll(3,TimeUnit.SECONDS);
        expect(r!=null,"missing UI result");return r;
    }
    static void request(boolean beta) throws Exception {
        Boolean result=requests.poll(3,TimeUnit.SECONDS);
        expect(result!=null&&result==beta,"wrong request channel");
    }
    static void noRequest() throws Exception {
        expect(requests.poll(150,TimeUnit.MILLISECONDS)==null,"unexpected automatic retry/network check");
    }
    static void expect(boolean b,String why){if(!b)throw new AssertionError(why);}
    static void reset(boolean beta){
        listener=null;
        setUpdateChannel(UpdateHelper.UPDATE_CHANNEL_RELEASE,beta);
        setAutoHours(6);
        prefs().putLong(KEY_LAST_CHECK,0);available=null;availableChecked=lastFailed=false;availableAt=0;problem=null;
        checking=false;offers.set(0);notes.set(0);completions=bulletins=0;failLookup=false;
        BuildVars.BUILD_VERSION_STRING="1.8.0";
        expect(ui.isEmpty()&&requests.isEmpty()&&versionRequests.isEmpty(),"unexpected stale test work");
    }

    public static void main(String[] args) throws Exception {
        // A legacy Off selection must agree with the Expressive update screen's
        // interval chips. Explicitly choosing a positive interval there must
        // resume periodic checks, even if it equals the remembered interval.
        reset(false);
        setUpdateChannel(UpdateHelper.UPDATE_OFF, false);
        expect(autoHours()==0, "native interval UI reports periodic checks while channel is Off");
        check(false);refreshAvailable(null);noRequest();
        setAutoHours(6);
        expect(autoHours()==6&&NaConfig.INSTANCE.getAutoUpdateChannel().Int()!=UpdateHelper.UPDATE_OFF,
                "time interval did not re-enable automatic checking");
        check(false);request(false);response().run();
        expect(available()!=null&&!available().beta&&offers.get()==1,
                "automatic checking did not restart on the selected Stable channel");

        // Off is a separate legacy policy, not a destructive interval migration:
        // reopening the old channel selector should restore the saved interval.
        reset(true);
        setAutoHours(12);
        setUpdateChannel(UpdateHelper.UPDATE_OFF, false);
        expect(autoHours()==0, "Off did not override remembered interval");
        setAutoHours(0); // selecting the already-visible Off chip is a no-op
        setUpdateChannel(UpdateHelper.UPDATE_CHANNEL_RELEASE, true);
        expect(autoHours()==12, "legacy Off destroyed the remembered interval");

        // Beta opt-in can be selected independently of periodic polling. Restore
        // that choice when the native interval explicitly turns polling back on.
        reset(false);
        setUpdateChannel(UpdateHelper.UPDATE_OFF, false);
        setBetaUpdates(true);
        setAutoHours(1);
        expect(autoHours()==1&&betaUpdates(),"positive interval lost explicitly selected Beta policy");
        check(false);request(true);response().run();
        expect(available()!=null&&available().beta&&offers.get()==1,"re-enabled interval queried wrong channel");

        // A user choosing an enabled channel is an immediate, explicit
        // check even when periodic background polling is disabled.
        reset(false);setAutoHours(0);
        check(false);refreshAvailable(null);noRequest();
        long manualRadio=setUpdateChannel(UpdateHelper.UPDATE_CHANNEL_RELEASE,true);
        checkSelectedChannel(manualRadio);request(true);response().run();
        expect(offers.get()==1&&hasChecked()&&available()!=null&&available().beta&&!checking,
                "chosen channel should check immediately with periodic Off");
        check(false);refreshAvailable(null);noRequest();

        // A pending selection check still owns only its current slot, never a
        // later selection or manual check. Interval zero is not an excuse to
        // accept a stale result or start another periodic check.
        reset(false);setAutoHours(0);
        long betaRadio=setUpdateChannel(UpdateHelper.UPDATE_CHANNEL_RELEASE,true);
        checkSelectedChannel(betaRadio);request(true);Runnable oldRadio=response();
        checkSelectedChannel(betaRadio);checkNow(()->completions++);noRequest();
        long stableRadio=setUpdateChannel(UpdateHelper.UPDATE_CHANNEL_RELEASE,false);
        checkSelectedChannel(betaRadio);noRequest();
        checkSelectedChannel(stableRadio);request(false);Runnable freshRadio=response();
        oldRadio.run();
        expect(checking&&available()==null&&lastCheck()==0&&offers.get()==0&&completions==0,
                "obsolete interval-zero radio result touched current slot");
        freshRadio.run();
        expect(!checking&&available()!=null&&!available().beta&&offers.get()==1,
                "fresh interval-zero Stable selection lost");
        check(false);refreshAvailable(null);noRequest();

        reset(false);setAutoHours(0);
        long offRadio=setUpdateChannel(UpdateHelper.UPDATE_CHANNEL_RELEASE,true);
        lookupHeld=new java.util.concurrent.CountDownLatch(1);
        checkSelectedChannel(offRadio);request(true);
        long offSelection=setUpdateChannel(UpdateHelper.UPDATE_OFF,false);
        lookupHeld.countDown();Runnable offRadioResult=response();lookupHeld=null;
        checkSelectedChannel(offSelection);checkSelectedChannel(offRadio);noRequest();
        checkNow(()->completions++);request(false);Runnable explicitManual=response();
        offRadioResult.run();
        expect(checking&&available()==null&&lastCheck()==0&&offers.get()==0&&notes.get()==1,
                "retired interval-zero radio started follow-up or touched manual slot");
        explicitManual.run();
        expect(!checking&&available()!=null&&!available().beta&&completions==1&&offers.get()==0,
                "explicit manual check blocked after interval-zero radio cancellation");
        check(false);refreshAvailable(null);noRequest();

        // Changing the periodic preference still retires already pending work
        // through its generation, rather than reviving a stale selection.
        reset(false);setAutoHours(0);
        long changedInterval=setUpdateChannel(UpdateHelper.UPDATE_CHANNEL_RELEASE,true);
        checkSelectedChannel(changedInterval);request(true);Runnable intervalRadio=response();
        setAutoHours(6);intervalRadio.run();
        expect(!checking&&available()==null&&lastCheck()==0&&offers.get()==0,
                "changed interval revived obsolete selection request");
        noRequest();

        // Both prior channels: the real pre-fix Beta retry and Stable publication
        // happened after this completed network response was queued for UI delivery.
        for(boolean beta:new boolean[]{true,false}){
            reset(beta);check(false);request(beta);Runnable obsolete=response();
            long selection=setUpdateChannel(UpdateHelper.UPDATE_OFF,false);
            obsolete.run();
            expect(!checking&&available()==null&&!hasChecked()&&!lastCheckFailed()&&lastCheck()==0
                    &&offers.get()==0,"automatic result survived Off: "+(beta?"Beta":"Stable"));
            expect(!isEnabledChannelSelection(selection),"Off selection considered enabled");
            noRequest();
            check(false);refreshAvailable(()->completions++);noRequest();
        }

        // A request already in flight cannot be recalled, but disabling it while
        // waiting for its result must suppress subsequent changelog/network work.
        reset(true);lookupHeld=new java.util.concurrent.CountDownLatch(1);
        check(false);request(true);setUpdateChannel(UpdateHelper.UPDATE_OFF,false);
        lookupHeld.countDown();response().run();lookupHeld=null;
        expect(!checking&&notes.get()==0&&available()==null&&lastCheck()==0&&offers.get()==0,"Off during lookup started follow-up work");
        noRequest();

        reset(true);BuildVars.BUILD_VERSION_STRING="1.9.2-abcdef0";
        check(false);request(true);response().run();
        expect(available()!=null&&available().beta&&offers.get()==1,
                "Beta opt-in missed same-series higher Android build");
        expect(versionRequests.poll(150,TimeUnit.MILLISECONDS)==null,
                "same-series newer Beta needed a commit/timestamp fallback");

        // Same semantic version uses a real commit comparison, then a timestamp
        // fallback on compare 404. Off while compare is in flight must retire
        // this automatic request before the second actual endpoint is called.
        reset(false);BuildVars.BUILD_VERSION_STRING="1.9.2";
        compareHeld=new java.util.concurrent.CountDownLatch(1);
        check(false);request(false);
        String compare=versionRequests.poll(3,TimeUnit.SECONDS);
        expect(compare!=null&&compare.contains("/compare/"),"equal version did not compare commit");
        setUpdateChannel(UpdateHelper.UPDATE_OFF,false);
        compareHeld.countDown();response().run();compareHeld=null;
        expect(versionRequests.poll(150,TimeUnit.MILLISECONDS)==null,"automatic compare fallback started after Off");
        expect(!checking&&available()==null&&lastCheck()==0&&offers.get()==0&&notes.get()==0,"retired comparison published");
        // Explicit manual check of that same version while Off still uses both
        // compare and timestamp fallback and publishes the valid result.
        checkNow(()->completions++);request(false);
        String manualCompare=versionRequests.poll(3,TimeUnit.SECONDS);
        String manualTag=versionRequests.poll(3,TimeUnit.SECONDS);
        expect(manualCompare!=null&&manualCompare.contains("/compare/")&&manualTag!=null&&manualTag.contains("/releases/tags/"),"manual equal-version fallback blocked");
        response().run();
        expect(!checking&&available()!=null&&completions==1&&lastCheck()>0,"manual same-version result lost");

        // Stable→Off→Stable has no beta toggle. A fresh check must own its result,
        // and the old completion may not clear its progress or mark a check done.
        reset(false);check(false);request(false);Runnable first=response();
        long off=setUpdateChannel(UpdateHelper.UPDATE_OFF,false);
        long on=setUpdateChannel(UpdateHelper.UPDATE_CHANNEL_RELEASE,false);
        expect(off!=on&&isEnabledChannelSelection(on)&&!isEnabledChannelSelection(off),"Off A-B-A did not retire generation");
        check(false);request(false);Runnable fresh=response();
        first.run();
        expect(checking&&available()==null&&lastCheck()==0&&offers.get()==0,"obsolete automatic job touched newer job");
        fresh.run();expect(!checking&&available()!=null&&lastCheck()>0&&offers.get()==1,"fresh auto result lost");

        // A legacy channel-radio dispatch that already fired is still bound
        // to that selection, not an unrestricted explicit manual update link.
        reset(false);prefs().putLong(KEY_LAST_CHECK,System.currentTimeMillis());
        long radio=setUpdateChannel(UpdateHelper.UPDATE_CHANNEL_RELEASE,true);
        checkSelectedChannel(radio);request(true);Runnable radioResult=response();
        setUpdateChannel(UpdateHelper.UPDATE_OFF,false);radioResult.run();
        expect(!checking&&available()==null&&offers.get()==0&&bulletins==0,"radio-origin check offered after Off");
        noRequest();
        long newRadio=setUpdateChannel(UpdateHelper.UPDATE_CHANNEL_RELEASE,true);
        checkSelectedChannel(radio);noRequest();
        // A currently selected channel still checks immediately, bypassing only
        // the interval; an ordinary enabled result is offered as before.
        checkSelectedChannel(newRadio);request(true);response().run();
        expect(!checking&&available()!=null&&available().beta&&offers.get()==1,"current radio check not offered");

        // Off while a passive banner refresh is pending: no cached offer, no retry.
        reset(true);refreshAvailable(()->completions++);request(true);Runnable banner=response();
        setUpdateChannel(UpdateHelper.UPDATE_OFF,false);banner.run();
        expect(!checking&&available()==null&&!hasChecked()&&lastCheck()==0&&offers.get()==0&&completions==1,"obsolete passive refresh published");
        noRequest();

        // Explicit manual check remains available while Off; manual channel changes
        // still follow the latest selected channel as the existing contract requires.
        checkNow(()->completions++);request(false);response().run();
        expect(!checking&&available()!=null&&!available().beta&&offers.get()==0&&completions==2,"manual check while Off blocked");
        check(true);request(false);response().run();
        expect(offers.get()==1&&!checking,"explicit manual offer while Off blocked");
        final boolean[] raw={false};fetchDetailed((found,newer,failed,reason,stale)->raw[0]=!stale&&found!=null&&!found.beta);
        request(false);response().run();expect(raw[0],"manual sheet check while Off blocked");
        reset(true);checkNow(()->completions++);request(true);Runnable oldManual=response();
        setUpdateChannel(UpdateHelper.UPDATE_OFF,false);oldManual.run();request(false);
        response().run();expect(!checking&&available()!=null&&!available().beta&&completions==1,"manual check no longer follows channel");

        // Automatic interval Off is the same user intent, and a pending automatic
        // response must not suppress a new manual request after disabling it.
        reset(false);check(false);request(false);Runnable oldInterval=response();
        setAutoHours(0);checkNow(()->completions++);request(false);Runnable manual=response();
        oldInterval.run();expect(checking&&lastCheck()==0&&available()==null,"retired auto cleared manual progress");
        manual.run();expect(!checking&&available()!=null&&offers.get()==0&&completions==1,"manual result lost after interval Off");
        check(false);refreshAvailable(null);noRequest();

        // A listener can change policy synchronously during completion. It must
        // not permit an automatic offer after the user just selected Off.
        reset(true);check(false);request(true);Runnable terminal=response();
        listener=()->{if(!checking&&available()!=null)setUpdateChannel(UpdateHelper.UPDATE_OFF,false);};
        terminal.run();listener=null;
        expect(!checking&&available()==null&&offers.get()==0,"reentrant Off still opened automatic offer");
        noRequest();

        // The start notification itself can invalidate the scope before the
        // worker runs. No new network check may start from that old scope.
        reset(true);
        listener=()->{if(checking)setUpdateChannel(UpdateHelper.UPDATE_OFF,false);};
        check(false);response().run();listener=null;
        expect(!checking&&available()==null&&lastCheck()==0&&offers.get()==0,"retired scope started through notifier");
        noRequest();

        // Defensive terminal read even if another config path bypassed the common
        // setter (no generation event); it still must not offer while Off.
        reset(false);check(false);request(false);Runnable bypass=response();
        NaConfig.INSTANCE.config.n=UpdateHelper.UPDATE_OFF;bypass.run();
        expect(!checking&&available()==null&&offers.get()==0&&lastCheck()==0,"direct Off bypassed terminal policy");
        noRequest();

        // Ordinary automatic error and successful passive refresh still complete.
        reset(false);failLookup=true;check(false);request(false);response().run();
        expect(!checking&&lastCheckFailed()&&lastCheck()==0&&offers.get()==0,"automatic error state lost");
        failLookup=false;refreshAvailable(()->completions++);request(false);response().run();
        expect(!checking&&!lastCheckFailed()&&available()!=null&&hasChecked()&&lastCheck()>0&&offers.get()==0&&completions==1,"normal banner refresh lost");
    }
}
