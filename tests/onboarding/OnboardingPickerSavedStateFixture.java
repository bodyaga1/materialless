package app.exteraless.onboarding;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import static app.exteraless.onboarding.OnboardingPreferenceDraft.*;

/** Actual saved wizard state, appearance bundle and receipt reconciliation; no real picker/provider/installer. */
public class OnboardingPickerSavedStateFixture extends SetupBase {
    // PRODUCTION_STATE_CONSTANTS
    static final String OLD_PENDING="materialless_onboarding_picker_pending";
    static final String OLD_CODE="materialless_onboarding_picker_code";
    static final int OLD_REQUEST=27101;
    private final boolean fromSettings;
    private boolean directMigration,migrationHelpExpanded;
    private int reviewEditPage=-1,reviewOrigin=MIGRATE;
    private boolean appearanceCommitAttempted,appearanceCommitPartial,appearanceCommitRestart;
    private OnboardingImportSession.State importPhase;
    private int page=WELCOME;
    private int imported,skipped,failed;
    private boolean pickerOpen,pickerAwaiting,pickerNeedsRetry,importBusy,completing;
    private OnboardingPickerOrigin pickerOrigin;
    // Dialog consent is process/view-local. Only its retirement is exercised
    // in this saved-state harness; live consent methods have their own fixture.
    private Object activeTransitionConsent;
    private String importId;
    private int seenImported,seenSkipped,seenFailed,latestNotAttempted;
    private boolean importStopping,importInterrupted,importCanceled;
    private OnboardingPersonalization personalization;
    private OnboardingPersonalization.Draft draft;
    private Activity activity;
    private ReadingPosition pendingReadingPosition;
    private ReadingPosition measuredReading;
    private int captureCalls, readingCancels, shortcutAbandons;
    private ReadingPosition captureReadingPosition(){captureCalls++;return measuredReading;}
    private void cancelReadingRestore(){readingCancels++;}
    private void abandonShortcutReveal(){shortcutAbandons++;}

    OnboardingPickerSavedStateFixture(boolean fromSettings){this.fromSettings=fromSettings;}
    Activity getParentActivity(){return activity;}
    private static String getString(String value){return value;}
    private static String formatString(String value,Object... args){return String.format(java.util.Locale.US,value,args);}
    // PRODUCTION_METHODS

    static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
    static void equal(Object actual,Object expected,String label){if(!Objects.equals(actual,expected))throw new AssertionError(label+": expected "+expected+", got "+actual);}
    static Bundle appearance(){
        Bundle b=new Bundle();b.putInt("initialStyle",STYLE_MATERIAL);b.putInt("initialFont",0);
        b.putBoolean("initialDock",false);b.putBoolean("initialCards",false);b.putBoolean("initialMotion",true);b.putBoolean("initialLarge",false);
        b.putInt("style",STYLE_EXPRESSIVE);b.putInt("theme",THEME_DARK);b.putInt("font",2);
        b.putBoolean("dock",true);b.putBoolean("cards",true);b.putBoolean("motion",false);b.putBoolean("large",true);
        b.putInt("initialAvatarShape",-1);b.putInt("initialComposerShape",-1);b.putInt("initialAvatarPosition",-1);
        b.putInt("avatarShape",-1);b.putInt("composerShape",-1);b.putInt("avatarPosition",-1);
        int[] emptyMotion=new int[OnboardingPreferenceDraft.MotionChoices.COUNT];Arrays.fill(emptyMotion,-1);
        b.putIntArray("initialAnimations",emptyMotion);b.putIntArray("animations",emptyMotion);b.putBoolean("motionExpanded",false);
        b.putInt("initialPlayerStyle",-1);b.putInt("playerStyle",-1);b.putString("initialMessageActions",null);b.putString("messageActions",null);
        b.putInt("layoutPreset",PRESET_SIGNATURE);b.putBoolean("advancedExpanded",true);b.putInt("previewTab",0);return b;
    }
    static Bundle legacy(boolean pending,boolean active){
        Bundle b=new Bundle();b.putInt(STATE_PAGE,MIGRATE);b.putInt(STATE_REVIEW_EDIT,MIGRATE);
        b.putBoolean(STATE_DIRECT_MIGRATION,true);b.putBoolean(STATE_MIGRATION_HELP,true);
        Bundle legacyDraft=appearance();legacyDraft.remove("previewTab");
        for(String key:new String[]{"initialAvatarShape","initialComposerShape","initialAvatarPosition","avatarShape","composerShape","avatarPosition","initialAnimations","animations","motionExpanded","initialPlayerStyle","playerStyle","initialMessageActions","messageActions"})legacyDraft.remove(key);b.putBundle(STATE_DRAFT,legacyDraft);b.putInt(STATE_IMPORTED,4);b.putInt(STATE_SKIPPED,2);b.putInt(STATE_FAILED,1);
        b.putString(STATE_IMPORT_ID,"test-batch");b.putIntArray(STATE_IMPORT_SEEN,new int[]{2,1,1});
        b.putBoolean(STATE_IMPORT_ACTIVE,active);b.putBoolean(STATE_IMPORT_INTERRUPTED,false);
        b.putBoolean(OLD_PENDING,pending);b.putInt(OLD_CODE,pending?OLD_REQUEST:-1);return b;
    }
    static void assertAppearance(OnboardingPickerSavedStateFixture host,String label){
        require(host.draft!=null,label+" actual restored appearance draft exists");
        equal(host.draft.toBundle(),appearance(),label+" all initial/current staged preferences and UI expansion/preset preserved");
    }
    static void assertSavedCounters(OnboardingPickerSavedStateFixture host,String label){
        equal(host.importId,"test-batch",label+" retained migration receipt id");
        equal(Arrays.asList(host.imported,host.skipped,host.failed),Arrays.asList(4,2,1),label+" cumulative confirmed receipt totals preserved");
        equal(Arrays.asList(host.seenImported,host.seenSkipped,host.seenFailed),Arrays.asList(2,1,1),label+" per-import seen counters preserved");
    }
    static void assertPickerRetired(OnboardingPickerSavedStateFixture host,String label){
        require(!host.pickerOpen&&!host.pickerAwaiting&&host.pickerOrigin==null,label+" saved picker authorization never restored");
    }
    static void legacyPending(){
        OnboardingPluginImport.current=null;
        for(boolean settings:new boolean[]{false,true}){
            OnboardingPickerSavedStateFixture host=new OnboardingPickerSavedStateFixture(settings);
            host.restoreSelfArgs(legacy(true,false));
            equal(host.page,MIGRATE,"legacy pending restoration keeps wizard migration page");equal(host.reviewEditPage,MIGRATE,"legacy review edit return target preserved");
            require(host.directMigration&&host.migrationHelpExpanded,"direct route and help expansion preserved");
            equal(host.reviewOrigin,MIGRATE,"legacy state without review origin falls back to actual migration route");
            assertAppearance(host,"legacy pending");assertSavedCounters(host,"legacy pending");
            assertPickerRetired(host,"legacy process recreation");
            require(host.pickerNeedsRetry,"lost legacy selection explains safe retry instead of reauthorization");
            require(host.migrationStatus().contains(R.string.OBPickerSelectionInterrupted),"localized choose-again hint explains retired legacy picker");
            require(!host.importBusy&&!host.importInterrupted&&!host.importCanceled,"lost file selection is not an interrupted/failed import");
            host.activity=new Activity();host.syncImport();assertSavedCounters(host,"legacy pending after attachment without active import");
            Bundle saved=new Bundle();host.saveSelfArgs(saved);
            require(!saved.containsKey(OLD_CODE),"new saved state never serializes a reusable picker request code");
            require(saved.getBoolean(STATE_PICKER_RETRY,false),"retry hint survives another process recreation");
            OnboardingPickerSavedStateFixture recreated=new OnboardingPickerSavedStateFixture(settings);recreated.restoreSelfArgs(saved);
            assertPickerRetired(recreated,"second recreation never revives old request");require(recreated.pickerNeedsRetry,"second recreation preserves retry hint");assertAppearance(recreated,"second recreation");assertSavedCounters(recreated,"second recreation");
        }
    }
    static void liveSaveAndCancel(){
        OnboardingPluginImport.current=null;
        OnboardingPickerSavedStateFixture live=new OnboardingPickerSavedStateFixture(true);
        live.page=MIGRATE;live.directMigration=true;live.draft=OnboardingPersonalization.Draft.fromBundle(appearance());
        live.activity=new Activity();OnboardingPickerOrigin original=new OnboardingPickerOrigin();
        live.pickerOrigin=original;live.pickerOpen=live.pickerAwaiting=true;
        Object oldConsent=new Object();live.activeTransitionConsent=oldConsent;
        Bundle saved=new Bundle();live.saveSelfArgs(saved);
        require(saved.getBoolean(OLD_PENDING,false),"real live selection saved only as an interrupted-selection hint");
        require(!saved.containsKey(OLD_CODE),"new process bundle never carries picker command code");
        require(live.pickerOrigin==original&&original.releases==0&&live.pickerAwaiting,"saving instance state alone must not revoke the same live Activity ticket");
        require(live.activeTransitionConsent==oldConsent,"saving state does not consume an unrelated same-instance live consent");
        OnboardingPickerSavedStateFixture recreated=new OnboardingPickerSavedStateFixture(true);recreated.restoreSelfArgs(saved);
        assertPickerRetired(recreated,"replacement wizard cannot inherit live process ticket");
        require(recreated.activeTransitionConsent==null,"replacement wizard cannot inherit an old dialog authorization");
        require(recreated.pickerNeedsRetry&&recreated.migrationStatus().contains(R.string.OBPickerSelectionInterrupted),"replacement wizard offers explicit localized reselection");
        equal(recreated.page,MIGRATE,"replacement stays on migration page");assertAppearance(recreated,"replacement wizard");
        require(!recreated.importBusy&&!recreated.importInterrupted&&recreated.failed==0,"selection loss is not a fake transfer failure");
        // Defensive same-instance restore must release any old live ticket
        // without ever re-binding the saved number or retaining an origin.
        live.restoreSelfArgs(saved);equal(original.releases,1,"restore retires any existing ticket exactly once");assertPickerRetired(live,"same-instance restoration");
        require(live.activeTransitionConsent==null,"even same-instance restore invalidates previous dialog consent");
        OnboardingPickerOrigin canceled=new OnboardingPickerOrigin();live.pickerOrigin=canceled;live.pickerOpen=live.pickerAwaiting=true;
        live.retirePicker(false);equal(canceled.releases,1,"explicit cancel retires ticket");require(!live.pickerNeedsRetry,"explicit cancel is distinct from lost selection");
        Bundle canceledState=new Bundle();live.saveSelfArgs(canceledState);
        recreated=new OnboardingPickerSavedStateFixture(true);recreated.restoreSelfArgs(canceledState);
        assertPickerRetired(recreated,"canceled selection state");require(!recreated.pickerNeedsRetry,"explicit cancellation remains no-retry after recreation");
    }
    static void activeReceiptRecreation(){
        // Actual session snapshot recovery marks only a begun import as
        // interrupted, preserving known counts and deduplicating receipt deltas.
        OnboardingImportSession.Snapshot recovered=new OnboardingImportSession.Snapshot("test-batch",OnboardingImportSession.State.WAITING_INSTALLER,3,1,1,0).afterProcessDeath();
        OnboardingPluginImport.current=recovered;
        OnboardingPickerSavedStateFixture host=new OnboardingPickerSavedStateFixture(true);
        host.restoreSelfArgs(legacy(false,true));assertSavedCounters(host,"before journal reconciliation");assertAppearance(host,"active receipt restoration");
        host.activity=new Activity();host.syncImport();
        equal(host.importPhase,OnboardingImportSession.State.INTERRUPTED,"actual process-death receipt state retained");
        require(host.importInterrupted&&!host.importBusy,"abandoned import remains honest interrupted result");
        equal(Arrays.asList(host.imported,host.skipped,host.failed),Arrays.asList(5,2,1),"only one new confirmed import delta counted");
        equal(Arrays.asList(host.seenImported,host.seenSkipped,host.seenFailed),Arrays.asList(3,1,1),"latest receipt seen counters updated");
        host.syncImport();Bundle saved=new Bundle();host.saveSelfArgs(saved);
        OnboardingPickerSavedStateFixture next=new OnboardingPickerSavedStateFixture(true);next.restoreSelfArgs(saved);next.activity=new Activity();next.syncImport();
        equal(Arrays.asList(next.imported,next.skipped,next.failed),Arrays.asList(5,2,1),"same receipt and saved-state cycle do not double count");
        require(next.importInterrupted&&!next.importBusy,"interrupted receipt survives second recreation");assertPickerRetired(next,"active receipt does not rebind picker");
        assertAppearance(next,"active journal recreation");
    }
    static void committedReviewAndBounds(){
        OnboardingPluginImport.current=null;
        Bundle saved=legacy(true,false);saved.putBoolean(STATE_APPLY_ATTEMPTED,true);saved.putBoolean(STATE_APPLY_PARTIAL,true);saved.putBoolean(STATE_APPLY_RESTART,true);
        OnboardingPickerSavedStateFixture host=new OnboardingPickerSavedStateFixture(false);host.restoreSelfArgs(saved);
        equal(host.page,READY,"previous explicit appearance apply recovers to review rather than stale editor");equal(host.reviewEditPage,-1,"committed review invalidates stale edit destination");
        require(host.appearanceCommitAttempted&&host.appearanceCommitPartial&&host.appearanceCommitRestart,"all applied/restart flags carried over");assertAppearance(host,"committed review");assertSavedCounters(host,"committed review");assertPickerRetired(host,"committed legacy pending");require(!host.pickerNeedsRetry,"committed review does not revive migration retry UI");
        Bundle bad=new Bundle();bad.putInt(STATE_PAGE,-5);bad.putInt(STATE_REVIEW_EDIT,APPEARANCE);bad.putInt(STATE_IMPORTED,-4);bad.putInt(STATE_SKIPPED,-1);bad.putInt(STATE_FAILED,-2);bad.putIntArray(STATE_IMPORT_SEEN,new int[]{1,2});
        host=new OnboardingPickerSavedStateFixture(false);host.restoreSelfArgs(bad);
        equal(host.page,WELCOME,"old page bound to welcome");equal(host.reviewEditPage,-1,"stale unmatched review destination rejected");
        equal(Arrays.asList(host.imported,host.skipped,host.failed,host.seenImported,host.seenSkipped,host.seenFailed),Arrays.asList(0,0,0,0,0,0),"invalid count values clamped, malformed seen array ignored");
        require(host.draft==null,"absent draft remains absent");assertPickerRetired(host,"old state with no picker keys");
        bad.putInt(STATE_PAGE,99);host=new OnboardingPickerSavedStateFixture(true);host.restoreSelfArgs(bad);equal(host.page,READY,"old oversized page bound to review");
    }
    static void historicalReceiptAndDraft(){
        OnboardingPluginImport.current=new OnboardingImportSession.Snapshot("historic-batch",OnboardingImportSession.State.DONE,12,4,1);
        OnboardingPickerSavedStateFixture fresh=new OnboardingPickerSavedStateFixture(true);fresh.activity=new Activity();fresh.syncImport();
        require(fresh.importId==null&&!fresh.importBusy&&fresh.imported==0&&fresh.skipped==0&&fresh.failed==0,"fresh Settings wizard does not adopt historic successful receipt");
        Bundle saved=legacy(false,false);OnboardingPluginImport.current=new OnboardingImportSession.Snapshot("test-batch",OnboardingImportSession.State.DONE,2,1,1);
        fresh.restoreSelfArgs(saved);fresh.syncImport();assertSavedCounters(fresh,"restored matching terminal receipt is not historical-lost or double-counted");
        // A live appearance controller's snapshot wins over a stale stored
        // draft, just as ordinary layout recreation before this change.
        Bundle custom=appearance();custom.putInt("theme",THEME_LIGHT);custom.putInt("previewTab",3);custom.putInt("initialAvatarShape",2);custom.putInt("initialComposerShape",0);custom.putInt("initialAvatarPosition",1);
        custom.putInt("avatarShape",13);custom.putInt("composerShape",26);custom.putInt("avatarPosition",2);
        int[] initialMotion=custom.getIntArray("initialAnimations"),stagedMotion=custom.getIntArray("animations");
        initialMotion[OnboardingPreferenceDraft.MotionChoices.TYPE_SPEED]=300;stagedMotion[OnboardingPreferenceDraft.MotionChoices.TYPE_SPEED]=450;
        custom.putIntArray("initialAnimations",initialMotion);custom.putIntArray("animations",stagedMotion);custom.putBoolean("motionExpanded",true);
        custom.putInt("initialPlayerStyle",0);custom.putInt("playerStyle",1);custom.putString("initialMessageActions","1:0:");custom.putString("messageActions","1:1:");
        fresh.personalization=new OnboardingPersonalization(OnboardingPersonalization.Draft.fromBundle(custom));
        Bundle next=new Bundle();fresh.saveSelfArgs(next);
        equal(next.getBundle(STATE_DRAFT),custom,"live personalization snapshot remains authoritative on save");
        OnboardingPickerSavedStateFixture restored=new OnboardingPickerSavedStateFixture(true);restored.restoreSelfArgs(next);
        equal(restored.draft.toBundle(),custom,"current live draft and non-default preview tab survive recreation without applying prefs");assertPickerRetired(restored,"ordinary recreation");
        fresh.reviewOrigin=APPEARANCE;
        Bundle reviewBundle=new Bundle();fresh.saveSelfArgs(reviewBundle);
        restored.restoreSelfArgs(reviewBundle);equal(restored.reviewOrigin,APPEARANCE,"review retains actual appearance back route");
        reviewBundle.putInt(STATE_REVIEW_ORIGIN,1234);restored.restoreSelfArgs(reviewBundle);
        equal(restored.reviewOrigin,MIGRATE,"invalid restored review origin is rejected");
    }
    static void verifiedAppearanceRecovery(){
        OnboardingPluginImport.current=null;
        // These are the existing durable schema flags. New writer failures
        // set partial=true/restart=false; old font-only partial+restart stays
        // supported rather than being confused with an unconfirmed Boolean save.
        for(boolean partial:new boolean[]{false,true})for(boolean restart:new boolean[]{false,true}){
            OnboardingPickerSavedStateFixture live=new OnboardingPickerSavedStateFixture(true);
            live.page=READY;live.appearanceCommitAttempted=true;live.appearanceCommitPartial=partial;live.appearanceCommitRestart=restart;
            live.draft=OnboardingPersonalization.Draft.fromBundle(appearance());
            Bundle saved=new Bundle();live.saveSelfArgs(saved);
            require(saved.getBoolean(STATE_APPLY_ATTEMPTED)&&saved.getBoolean(STATE_APPLY_PARTIAL)==partial&&saved.getBoolean(STATE_APPLY_RESTART)==restart,"exact verified apply flags written to existing state schema");
            OnboardingPickerSavedStateFixture restored=new OnboardingPickerSavedStateFixture(true);restored.restoreSelfArgs(saved);
            require(restored.page==READY&&restored.appearanceCommitAttempted&&restored.appearanceCommitPartial==partial&&restored.appearanceCommitRestart==restart,"same confirmed or partial restart outcome restored without replay");
            Bundle again=new Bundle();restored.saveSelfArgs(again);
            require(again.getBoolean(STATE_APPLY_ATTEMPTED)&&again.getBoolean(STATE_APPLY_PARTIAL)==partial&&again.getBoolean(STATE_APPLY_RESTART)==restart,"second recreation never invents or drops verified restart");
            assertAppearance(restored,"verified appearance outcome");
        }
    }
    static void readingPositionState(){
        OnboardingPluginImport.current=null;
        // Real nested ReadingPosition and actual save/restore methods; only
        // the live measured View capture is replaced by a controlled seam.
        ReadingPosition position=new ReadingPosition(MIGRATE,MIGRATE,true,false,6,42,310);
        Bundle encoded=position.toBundle();
        equal(encoded.getInt("page",-1),MIGRATE,"reading page encoded");equal(encoded.getInt("review",-1),MIGRATE,"reading review return context encoded");
        require(encoded.getBoolean("direct")&&!encoded.getBoolean("applied"),"reading route context encoded");
        equal(encoded.getInt("anchor",-1),6,"semantic anchor index retained");equal(encoded.getInt("offset",0),42,"signed partial anchor offset retained");equal(encoded.getInt("scroll",0),310,"fallback dp offset retained");
        ReadingPosition decoded=ReadingPosition.fromBundle(encoded);require(decoded!=null&&decoded.matches(MIGRATE,MIGRATE,true,false),"exact reading context roundtrips");equal(decoded.toBundle(),encoded,"exact nested reading state roundtrip");
        require(!decoded.matches(READY,MIGRATE,true,false)&&!decoded.matches(MIGRATE,-1,true,false)&&!decoded.matches(MIGRATE,MIGRATE,false,false)&&!decoded.matches(MIGRATE,MIGRATE,true,true),"any page/review/route/apply context change invalidates anchor");
        OnboardingPickerSavedStateFixture ordinary=new OnboardingPickerSavedStateFixture(true);
        ordinary.restoreSelfArgs(legacy(true,false));equal(ordinary.shortcutAbandons,1,"restore invalidates process-local shortcut without reauthorizing it");require(ordinary.pendingReadingPosition==null,"legacy state without nested position starts at top");assertPickerRetired(ordinary,"legacy reading state");
        ordinary.measuredReading=position;
        Bundle liveState=new Bundle();ordinary.saveSelfArgs(liveState);
        equal(liveState.getBundle(STATE_READING),encoded,"ordinary measured reading position stored, not zero");
        require(ordinary.pickerNeedsRetry,"reading save never alters prior picker retry hint");
        OnboardingPickerSavedStateFixture recreated=new OnboardingPickerSavedStateFixture(true);
        recreated.restoreSelfArgs(liveState);require(recreated.pendingReadingPosition!=null,"same-context recreation retains reading anchor until measured restore");
        equal(recreated.pendingReadingPosition.toBundle(),encoded,"pending restored reading position exact");assertAppearance(recreated,"reading recreation");assertPickerRetired(recreated,"reading recreation");assertSavedCounters(recreated,"reading recreation");
        // Android may save instance state again before the restored scroll view
        // has completed layout. That transient zero must not replace the anchor.
        recreated.measuredReading=new ReadingPosition(MIGRATE,MIGRATE,true,false,-1,0,0);
        Bundle beforeLayout=new Bundle();recreated.saveSelfArgs(beforeLayout);equal(beforeLayout.getBundle(STATE_READING),encoded,"pending measured restore survives repeat save before layout");
        require(recreated.pendingReadingPosition!=null,"saving state does not consume same-instance pending anchor");
        OnboardingPickerSavedStateFixture second=new OnboardingPickerSavedStateFixture(false);second.restoreSelfArgs(beforeLayout);equal(second.pendingReadingPosition.toBundle(),encoded,"twice recreated exact anchor retained");assertPickerRetired(second,"second reading recreation");
        // True page/review transition or changed normalized commit context
        // cannot adopt the old page anchor supplied by a legacy bundle.
        Bundle wrongPage=legacy(false,false);wrongPage.putInt(STATE_PAGE,READY);wrongPage.putBundle(STATE_READING,encoded);
        second.restoreSelfArgs(wrongPage);require(second.page==READY&&second.pendingReadingPosition==null,"old page anchor rejected after true page change");
        Bundle wrongReview=legacy(false,false);wrongReview.putInt(STATE_REVIEW_EDIT,-1);wrongReview.putBundle(STATE_READING,encoded);second.restoreSelfArgs(wrongReview);require(second.pendingReadingPosition==null,"old review route anchor rejected");
        Bundle committed=legacy(true,false);committed.putBoolean(STATE_APPLY_ATTEMPTED,true);committed.putBundle(STATE_READING,encoded);second.restoreSelfArgs(committed);require(second.page==READY&&second.pendingReadingPosition==null&&second.appearanceCommitAttempted,"committed appearance normalized READY cannot inherit migration anchor");assertPickerRetired(second,"committed context");
        Bundle noAnchor=legacy(false,false);second.restoreSelfArgs(noAnchor);require(second.pendingReadingPosition==null,"older bundle can replace a pending new anchor with no reading state");
        second.restoreSelfArgs(beforeLayout);require(second.pendingReadingPosition!=null,"same-context anchor ready before page change");second.page=READY;second.reviewEditPage=-1;second.measuredReading=null;
        Bundle reused=beforeLayout;second.saveSelfArgs(reused);require(!reused.containsKey(STATE_READING),"true page transition removes stale optional reading state even in reused bundle");
        second.restoreSelfArgs(liveState);require(second.pendingReadingPosition!=null,"reading restored again on exact page");second.restoreSelfArgs(null);require(second.pendingReadingPosition==null,"null state cancels pending reading restore");
        Bundle malformed=position.toBundle();malformed.putInt("page",99);require(ReadingPosition.fromBundle(malformed)==null,"out-of-scope nested page rejected");
        require(ReadingPosition.fromBundle(null)==null&&ReadingPosition.fromBundle(new Bundle())==null,"missing or empty reading state rejected");
        ReadingPosition top=new ReadingPosition(MIGRATE,MIGRATE,true,false,5,50,0);
        Bundle topState=top.toBundle();equal(topState.getInt("scroll",-1),0,"zero fallback always represents top");equal(topState.getInt("anchor",0),-1,"top must never become anchored to lower content");equal(topState.getInt("offset",-1),0,"top has no stale anchor offset");
        ReadingPosition signed=new ReadingPosition(MIGRATE,MIGRATE,true,false,5,-27,120);
        equal(ReadingPosition.fromBundle(signed.toBundle()).toBundle().getInt("offset",0),-27,"negative offset before next visible row remains signed");
        Bundle ranged=encoded; ranged.putInt("anchor",Integer.MAX_VALUE);ranged.putInt("offset",Integer.MIN_VALUE);ranged.putInt("scroll",Integer.MAX_VALUE);
        ReadingPosition bounded=ReadingPosition.fromBundle(ranged);
        if(bounded!=null){Bundle safe=bounded.toBundle();require(safe.getInt("anchor",-1)>=-1&&safe.getInt("anchor",-1)<=255,"malformed anchor index stays in supported bound");require(safe.getInt("offset",0)>=-100000&&safe.getInt("offset",0)<=100000,"malformed signed offset bounded");require(safe.getInt("scroll",0)>=0&&safe.getInt("scroll",0)<=100000,"malformed fallback dp bounded");}

    }
    static void pickerIntentCompatibility(){
        Intent intent=OnboardingPluginImport.createPickerIntent();
        equal(intent.action,Intent.ACTION_OPEN_DOCUMENT,"existing authorized SAF document picker action unchanged");
        require(intent.openable&&intent.multiple,"openable multi-file selection retained");equal(intent.type,"*/*","provider-neutral plugin picker MIME retained");
        equal(intent.flags,Intent.FLAG_GRANT_READ_URI_PERMISSION,"only normal explicit read grant requested");
    }
    public static void main(String[] args){
        switch(args[0]){case "legacy-pending":legacyPending();break;case "live-save-cancel":liveSaveAndCancel();break;case "receipt":activeReceiptRecreation();break;case "review-bounds":committedReviewAndBounds();break;case "history-draft":historicalReceiptAndDraft();break;case "appearance-outcome":verifiedAppearanceRecovery();break;case "reading-state":readingPositionState();break;case "intent":pickerIntentCompatibility();break;default:throw new AssertionError(args[0]);}
    }
}
class SetupBase {public void saveSelfArgs(Bundle args){}public void restoreSelfArgs(Bundle args){}}
class Activity {}
class OnboardingPickerOrigin {int releases;void releaseRequest(){releases++;}}
class Bundle {
    private final Map<String,Object> values=new HashMap<>();
    void putInt(String k,int v){values.put(k,v);}int getInt(String k){return getInt(k,0);}int getInt(String k,int d){Object v=values.get(k);return v instanceof Integer?(Integer)v:d;}
    void putBoolean(String k,boolean v){values.put(k,v);}boolean getBoolean(String k){return getBoolean(k,false);}boolean getBoolean(String k,boolean d){Object v=values.get(k);return v instanceof Boolean?(Boolean)v:d;}
    void putString(String k,String v){values.put(k,v);}String getString(String k){Object v=values.get(k);return v instanceof String?(String)v:null;}
    void putIntArray(String k,int[] v){values.put(k,v.clone());}int[] getIntArray(String k){Object v=values.get(k);return v instanceof int[]?((int[])v).clone():null;}
    void putBundle(String k,Bundle v){values.put(k,v);}Bundle getBundle(String k){Object v=values.get(k);return v instanceof Bundle?(Bundle)v:null;}
    boolean containsKey(String k){return values.containsKey(k);}
    void remove(String k){values.remove(k);}
    @Override public boolean equals(Object o){
        if(!(o instanceof Bundle))return false;
        Map<String,Object> other=((Bundle)o).values;if(!values.keySet().equals(other.keySet()))return false;
        for(String key:values.keySet())if(!Objects.deepEquals(values.get(key),other.get(key)))return false;
        return true;
    }
    @Override public int hashCode(){int hash=0;for(Map.Entry<String,Object> e:values.entrySet())hash+=e.getKey().hashCode()^(e.getValue() instanceof int[] a?Arrays.hashCode(a):Objects.hashCode(e.getValue()));return hash;}@Override public String toString(){return values.toString();}
}
class InterfaceFonts {static final int DEFAULT=0,LAST_FAMILY=7;}
class OnboardingPersonalization {
    final Draft current;OnboardingPersonalization(Draft draft){current=draft;}Draft snapshot(){return current;}
    static final class Draft {
        private final OnboardingPreferenceDraft value;private final boolean advancedExpanded;private final int previewTab;
        // PRODUCTION_DRAFT
    }
    // PRODUCTION_FONT_VALIDATOR
}
class Intent {
    static final String ACTION_OPEN_DOCUMENT="android.intent.action.OPEN_DOCUMENT",CATEGORY_OPENABLE="android.intent.category.OPENABLE",EXTRA_ALLOW_MULTIPLE="android.intent.extra.ALLOW_MULTIPLE";
    static final int FLAG_GRANT_READ_URI_PERMISSION=1;final String action;boolean openable,multiple;String type;int flags;
    Intent(String action){this.action=action;}Intent addCategory(String value){openable=CATEGORY_OPENABLE.equals(value);return this;}
    Intent setType(String value){type=value;return this;}Intent putExtra(String key,boolean value){if(EXTRA_ALLOW_MULTIPLE.equals(key))multiple=value;return this;}Intent addFlags(int value){flags|=value;return this;}
}
class OnboardingPluginImport {
    static OnboardingImportSession.Snapshot current;
    static OnboardingImportSession.Snapshot latest(Activity activity){return current;}
    static boolean isPickerRequest(int code){return code>=27101&&code<=27356;}
    // PRODUCTION_PICKER_INTENT
}
class R {static class string { // RESOURCE_STUBS
}}

class OnboardingMessageActionsPanel { static boolean valid(String value){return value!=null && value.matches("1:[0-9]+:");} }
