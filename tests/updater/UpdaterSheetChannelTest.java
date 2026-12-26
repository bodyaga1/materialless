import java.util.ArrayList;
import java.util.List;

class SheetBase {
    int dismissals;
    public void dismiss() { dismissals++; }
}

/** Real UpdaterSheet state methods, with deterministic main-thread callbacks and no network. */
public class UpdaterSheetChannelTest extends SheetBase {
    static final int STATE_CHECKING=0, STATE_LATEST=1, STATE_AVAILABLE=2, STATE_FAILED=3;
    static final int[] CHANNELS={0,1,2}, CHANNEL_INFO={20,21,22};
    static final int accent=1, resourcesProvider=1;
    final Fragment fragment=new Fragment();
    final ImageView statusImage=new ImageView();
    final View statusProgress=new View();
    final TextView statusTitle=new TextView(), statusSubtitle=new TextView(), actionButton=new TextView(), channelInfo=new TextView();
    final Notes notesView=new Notes();
    final ScrollView notesScroll=new ScrollView();
    final LineProgressView progressView=new LineProgressView();
    final TextView[] channelSegments={new TextView(),new TextView(),new TextView()};

    // PRODUCTION_FIELDS
    // PRODUCTION_METHODS

    UpdaterSheetChannelTest() { updateChannel(); check(); }
    void animateLayout() {}
    int getThemedColor(int c) { return c; }
    static int dp(int d) { return d; }
    static String getString(int id) { return Integer.toString(id); }

    static class View {
        static final int VISIBLE=0, GONE=8;
        int visibility=VISIBLE; boolean enabled=true;
        View parent;
        void setVisibility(int v) { visibility=v; }
        void setEnabled(boolean v) { enabled=v; }
        void setAlpha(float v) {}
        void setBackground(Object o) {}
        View getParent() { return parent==null ? new View() : parent; }
    }
    static class TextView extends View {
        String text="";
        void setText(CharSequence s) { text=s==null ? "" : s.toString(); }
        void setTextColor(int c) {}
        void setTypeface(Object t) {}
    }
    static class ImageView extends View {
        void setImageResource(int id) {}
        void setColorFilter(Object o) {}
    }
    static class Notes {
        String text="", revisions="";
        void update(String v,String n,String r,int provider) { text=n; revisions=r; }
    }
    static class ScrollView extends View { void scrollTo(int x,int y) {} }
    static class LineProgressView extends View { float value; void setProgress(float v,boolean animate) { value=v; } }
    static class Fragment { Activity getParentActivity() { return new Activity(); } }
    static class Activity {}
    static class TextUtils { static boolean isEmpty(CharSequence c) { return c==null||c.length()==0; } }
    static class ColorUtils { static int setAlphaComponent(int c,int a) { return c; } }
    static class PorterDuff { enum Mode { SRC_IN } }
    static class PorterDuffColorFilter { PorterDuffColorFilter(int c,PorterDuff.Mode m) {} }
    static class Theme {
        static final int key_dialogTextBlack=1,key_featuredStickers_buttonText=2,key_text_RedRegular=3,key_listSelector=4,RIPPLE_MASK_ROUNDRECT_6DP=5;
        static class AdaptiveRipple { static Object filledRect(int c,int r) { return null; } }
        static Object createSelectorDrawable(int c,int mask) { return null; }
        static Object createCircleDrawable(int d,int c) { return null; }
    }
    static class AndroidUtilities {
        static Object bold() { return null; }
        static String formatFileSize(long n) { return n+" bytes"; }
    }
    static class LocaleController {
        static String formatString(int id,Object... a) { return id+java.util.Arrays.toString(a); }
        static String formatDateAudio(long time,boolean shortForm) { return ""+time; }
        static LocaleController getInstance() { return new LocaleController(); }
        java.text.SimpleDateFormat getFormatterDayMonth() { return new java.text.SimpleDateFormat("MM/dd"); }
    }
    static class R {
        static class string {
            static final int OEUpdaterChecking=1,OEUpdaterLatest=2,OEUpdaterAvailable=3,OEUpdateCheckFailed=4,
                OEUpdaterFailedInfo=5,OEUpdaterCheckedJustNow=6,OEUpdaterCheckedAt=7,Cancel=8,OEUpdateInstallSize=9,
                OEUpdateInstall=10,TryAgain=11,OEUpdaterCheckAgain=12,OEUpdateDownloadProgress=13;
        }
        static class drawable { static final int msg_check=1,msg_download=2,msg_warning=3; }
    }
    static class UpdateHelper {
        static final int UPDATE_OFF=0,UPDATE_CHANNEL_RELEASE=1;
        static int cleaned;
        static void cleanAppUpdate() { cleaned++; }
    }
    static class NaConfig {
        static final NaConfig INSTANCE=new NaConfig();
        final Config config=new Config();
        Config getAutoUpdateChannel() { return config; }
        static class Config { int n=1; int Int() { return n; } void setConfigInt(int c) { n=c; } }
    }

    static class GitHubUpdater {
        static boolean beta=true;
        static long generation;
        static boolean canceled;
        static int cancellations, installs, submissions;
        static DownloadListener active;
        static final List<DetailedCheckCallback> checks=new ArrayList<>();
        static final List<ChannelSelection> selections=new ArrayList<>();
        private record ChannelSelection(boolean beta,long generation) {}
        static ChannelSelection channelSelection() { return new ChannelSelection(beta,generation); }
        static boolean betaUpdates() { return beta; }
        static void setBetaUpdates(boolean value) { if(beta!=value) {beta=value;generation++;} }
        static long setUpdateChannel(int channel, boolean value) {
            if (NaConfig.INSTANCE.config.n!=channel || beta!=value) {
                NaConfig.INSTANCE.config.n=channel;beta=value;generation++;
            }
            return generation;
        }
        static long lastCheck() { return 0; }
        static boolean isDownloading() { return active!=null; }
        static void cancelDownload() { if(active!=null) { canceled=true;cancellations++; } }
        interface DownloadListener { void onProgress(long done,long total); void onFinished(boolean success,boolean canceled); }
        interface DetailedCheckCallback { void onChecked(Release found,Boolean newer,boolean failed,String reason,boolean stale); }
        static class Release {
            final long channelGeneration;
            final boolean beta;
            final String v;
            long apkSize=100,published;
            Release(ChannelSelection selection,String name) { channelGeneration=selection.generation();beta=selection.beta();v=name; }
            String displayVersion() { return v; }
            String notes() { return v+" notes"; }
            String localizedRevisionNotes() { return v+" revisions"; }
        }
        // PRODUCTION_RELEASE_GENERATION
        static void fetchDetailed(DetailedCheckCallback callback) { checks.add(callback);selections.add(channelSelection()); }
        static Release reply(int i,String v,boolean newer,boolean failed) {
            ChannelSelection selection=selections.get(i);
            boolean stale=!selection.equals(channelSelection());
            Release release=failed||stale?null:new Release(selection,v);
            checks.get(i).onChecked(release,newer,failed,failed?"offline":null,stale);
            return release;
        }
        static Release requested;
        static void download(Activity activity,Release release,DownloadListener listener) {
            if(active!=null) return;
            submissions++;
            if(!mayHandOff(release,false)) { listener.onFinished(false,false);return; }
            active=listener;requested=release;canceled=false;
        }
        static DownloadListener finish(boolean ok) {
            DownloadListener listener=active;
            assertTrue(listener!=null,"missing download");
            active=null;
            boolean handoff=ok&&!canceled&&mayHandOff(requested,false);
            if(handoff) installs++;
            listener.onFinished(handoff,canceled);
            return listener;
        }
        static void reset(boolean betaEnabled) {
            beta=betaEnabled;generation=0;canceled=false;cancellations=installs=submissions=0;
            active=null;requested=null;checks.clear();selections.clear();
            NaConfig.INSTANCE.config.n=1;
        }
    }
    static void assertTrue(boolean b,String detail) { if(!b)throw new AssertionError(detail); }
    static void assertOffer(UpdaterSheetChannelTest sheet,String v) {
        assertTrue(sheet.state==STATE_AVAILABLE&&sheet.release!=null&&v.equals(sheet.release.v)
            &&sheet.notesScroll.visibility==View.VISIBLE&&sheet.notesView.text.equals(v+" notes")
            &&sheet.notesView.revisions.equals(v+" revisions")&&sheet.actionButton.enabled,"missing current "+v+" offer");
    }
    static void assertChecking(UpdaterSheetChannelTest sheet) {
        assertTrue(sheet.state==STATE_CHECKING&&sheet.release==null&&sheet.notesScroll.visibility==View.GONE
            &&sheet.progressView.visibility==View.GONE&&!sheet.actionButton.enabled,"obsolete offer/progress visible while checking");
    }

    public static void main(String[] args) {
        GitHubUpdater.reset(true);
        UpdaterSheetChannelTest sheet=new UpdaterSheetChannelTest();
        GitHubUpdater.reply(0,"Beta",true,false);assertOffer(sheet,"Beta");
        sheet.onAction();
        GitHubUpdater.DownloadListener old=GitHubUpdater.active;
        old.onProgress(30,100);
        assertTrue(sheet.progressView.visibility==View.VISIBLE&&sheet.progressView.value==0.3f,"normal progress missing");
        sheet.selectChannel(1);
        boolean immediatelyCleared=sheet.state==STATE_CHECKING&&sheet.release==null&&sheet.notesScroll.visibility==View.GONE
            &&sheet.progressView.visibility==View.GONE&&!sheet.actionButton.enabled;
        String waitingSubtitle=sheet.statusSubtitle.text;
        old.onProgress(80,100);
        boolean staleProgressIgnored=sheet.statusSubtitle.text.equals(waitingSubtitle);
        GitHubUpdater.finish(true);
        assertTrue(GitHubUpdater.installs==0&&GitHubUpdater.checks.size()==2&&sheet.state==STATE_CHECKING,
            "stale Beta completion restored old offer instead of checking Stable");
        assertTrue(immediatelyCleared&&staleProgressIgnored&&GitHubUpdater.cancellations==1,"switch did not immediately cancel/hide obsolete download");
        assertChecking(sheet);
        old.onFinished(true,false); // delayed or repeated terminal from superseded request
        assertTrue(GitHubUpdater.checks.size()==2&&sheet.dismissals==0,"old terminal superseded active check");
        GitHubUpdater.reply(1,"Stable",true,false);assertOffer(sheet,"Stable");
        old.onProgress(100,100);old.onFinished(false,false);
        assertOffer(sheet,"Stable");
        sheet.onAction();assertTrue(GitHubUpdater.requested.v.equals("Stable")&&sheet.downloading,"new Stable download not admitted");
        old.onFinished(true,false);old.onProgress(100,100);
        assertTrue(sheet.downloading&&sheet.dismissals==0&&sheet.progressView.value==0,"old callbacks changed current download");
        GitHubUpdater.active.onProgress(50,100);
        GitHubUpdater.finish(true);
        assertTrue(sheet.dismissals==1&&GitHubUpdater.installs==1&&!sheet.downloading,"normal success did not dismiss exactly once");

        // Failure and explicit cancellation without a channel switch keep the same valid offer.
        GitHubUpdater.reset(false);sheet=new UpdaterSheetChannelTest();GitHubUpdater.reply(0,"Stable",true,false);
        sheet.onAction();GitHubUpdater.finish(false);assertOffer(sheet,"Stable");
        assertTrue(GitHubUpdater.checks.size()==1&&!sheet.downloading&&sheet.progressView.visibility==View.GONE,"normal failure rechecked or remained busy");
        sheet.onAction();
        old=GitHubUpdater.active;old.onProgress(10,100);
        assertTrue(sheet.actionButton.text.equals(getString(R.string.Cancel)),"normal cancel unavailable");
        sheet.onAction();GitHubUpdater.finish(false);assertOffer(sheet,"Stable");
        assertTrue(GitHubUpdater.cancellations==1&&!sheet.downloading,"explicit cancel not completed");
        sheet.onAction();old.onFinished(false,true);
        assertTrue(sheet.downloading,"old canceled callback stopped retry");GitHubUpdater.finish(false);

        // Multiple channel changes while cancellation is outstanding request precisely the final channel.
        GitHubUpdater.reset(true);sheet=new UpdaterSheetChannelTest();GitHubUpdater.reply(0,"Beta",true,false);sheet.onAction();
        sheet.selectChannel(1);sheet.selectChannel(2);sheet.selectChannel(0);assertChecking(sheet);
        assertTrue(GitHubUpdater.checks.size()==1&&UpdateHelper.cleaned>0,"requery before previous download released");
        GitHubUpdater.finish(true);assertChecking(sheet);
        assertTrue(GitHubUpdater.checks.size()==2&&!GitHubUpdater.selections.get(1).beta()&&sheet.channelInfo.text.equals("20"),"final Off selection not checked");
        GitHubUpdater.reply(1,"Stable",false,false);
        assertTrue(sheet.state==STATE_LATEST&&sheet.actionButton.text.equals(getString(R.string.OEUpdaterCheckAgain)),"Off manual check did not recover");

        // A channel change from elsewhere while the sheet was open must not resurrect a prior Beta offer (A-B-A).
        GitHubUpdater.reset(true);sheet=new UpdaterSheetChannelTest();GitHubUpdater.reply(0,"Beta",true,false);
        GitHubUpdater.setBetaUpdates(false);GitHubUpdater.setBetaUpdates(true);
        sheet.onAction();assertChecking(sheet);
        assertTrue(GitHubUpdater.submissions==0&&GitHubUpdater.checks.size()==2,"stale generation submitted");
        GitHubUpdater.reply(1,"Beta new",true,false);sheet.onAction();
        GitHubUpdater.setBetaUpdates(false);GitHubUpdater.finish(true);assertChecking(sheet);
        assertTrue(GitHubUpdater.installs==0&&GitHubUpdater.checks.size()==3,"external stale completion did not recheck");
        GitHubUpdater.reply(2,"offline",false,true);
        assertTrue(sheet.state==STATE_FAILED&&sheet.actionButton.text.equals(getString(R.string.TryAgain)),"fresh check failure not retryable");
        sheet.onAction();GitHubUpdater.reply(3,"Stable",true,false);assertOffer(sheet,"Stable");

        // A stale in-flight manual check must not replace the newer selected result.
        GitHubUpdater.reset(true);sheet=new UpdaterSheetChannelTest();sheet.selectChannel(1);
        GitHubUpdater.reply(1,"Stable",true,false);GitHubUpdater.reply(0,"Old Beta",true,false);assertOffer(sheet,"Stable");
        assertTrue(GitHubUpdater.checks.size()==2,"old check issued duplicate fetch");

        // Dismissed while canceling: no fresh fetch or stale view mutation.
        GitHubUpdater.reset(true);sheet=new UpdaterSheetChannelTest();GitHubUpdater.reply(0,"Beta",true,false);sheet.onAction();
        sheet.selectChannel(1);sheet.dismiss();GitHubUpdater.finish(true);
        assertTrue(sheet.dismissals==1&&GitHubUpdater.installs==0&&GitHubUpdater.checks.size()==1,"dismissed sheet restarted obsolete work");
    }
}
