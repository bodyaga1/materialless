import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.io.DataInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.EOFException;
import java.security.*;
import app.exteraless.onboarding.OnboardingPreferenceDraft;
import static app.exteraless.onboarding.OnboardingPreferenceDraft.*;

/** Exact font apply/cache/validation and onboarding result methods with
 * synthetic SharedPreferences and inert in-memory File/Typeface boundaries. */
public class OnboardingFontPersistenceFixture {
    static final String FAMILY="family",LOCAL="local_face",FIRST="face-1.font",SECOND="face-2.font";
    static final FaultPrefs PREFS=new FaultPrefs();
    static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
    static void equal(Object actual,Object expected,String label){if(!Objects.equals(actual,expected))throw new AssertionError(label+": actual="+actual+" expected="+expected);}
    static OnboardingPreferenceDraft reset(int selected){
        PREFS.reset();File.reset();InterfaceFonts.resetForTest();FileLog.errors=0;AndroidUtilities.resetForTest();Theme.refreshes=0;Theme.throwRefresh=false;Theme.refreshHook=null;
        Typeface.missingAsset=false;Typeface.loads=0;Typeface.loadHook=null;BuiltInFeatures.redesign=true;AppearanceConfig.floatingDock.value=false;Toast.messages.clear();
        PREFS.seed(FAMILY,selected);PREFS.seed("weight_"+selected,0);PREFS.seed("unrelated",17);
        require(InterfaceFonts.selected()==selected,"fixture caches initial selected family");
        return new OnboardingPreferenceDraft(STYLE_MATERIAL,false,true,true,false,selected);
    }
    static void localFile(int slot,String name){PREFS.seed(slot==InterfaceFonts.CUSTOM?LOCAL:LOCAL+(slot-InterfaceFonts.CUSTOM),name);File.add(name);}
    static void noReplay(ApplyHost h){int commits=PREFS.commits,refresh=Theme.refreshes;h.save(false);h.personalization.apply();equal(PREFS.commits,commits,"font receipt one shot");equal(Theme.refreshes,refresh,"no repeated refresh");}
    static ApplyHost apply(OnboardingPreferenceDraft d){ApplyHost h=new ApplyHost(new OnboardingPersonalization(d));h.save(false);return h;}
    static void success(String kind){
        OnboardingPreferenceDraft d=reset(InterfaceFonts.DEFAULT);int family=InterfaceFonts.ROBOTO;
        if(kind.equals("local")){family=InterfaceFonts.CUSTOM;localFile(family,FIRST);}
        else if(kind.equals("bundled"))family=InterfaceFonts.BundledFont.INTER.id();
        d.font=family;d.dock=true;PREFS.seed("weight_"+family,2);
        ApplyHost h=apply(d);require(!h.appearanceCommitPartial&&h.appearanceCommitRestart,"verified font and dock success");
        equal(PREFS.disk.get(FAMILY),family,"family durable");equal(PREFS.disk.get("weight_"+family),2,"weight durable");
        equal(InterfaceFonts.selected(),family,"selected cache matches durable setting");equal(PREFS.commits,1,"font family+weight atomic commit");equal(PREFS.applies,0,"font never uses async apply");
        equal(PREFS.disk.get("unrelated"),17,"unrelated preference unchanged");
        require(PREFS.disk.containsKey("weight_"+family),"explicit raw weight presence");
        if(kind.equals("local"))equal(InterfaceFonts.local(family).source,FIRST,"saved local face from current backing");
        noReplay(h);
    }
    static void fault(String kind,String mode,String key){
        int family=kind.equals("local")?InterfaceFonts.CUSTOM:InterfaceFonts.ROBOTO;
        OnboardingPreferenceDraft d=reset(InterfaceFonts.DEFAULT);
        if(kind.equals("local")){localFile(family,FIRST);File.add(SECOND);}
        d.font=family;d.dock=true;PREFS.seed("weight_"+family,2);
        PREFS.mode=FaultPrefs.Mode.valueOf(mode);PREFS.failKey=key.equals("weight")?"weight_"+family:key.equals("path")?LOCAL:FAMILY;
        ApplyHost h=apply(d);
        require(h.appearanceCommitPartial&&h.personalization.didFontApplyFail()&&h.personalization.didFontApplyUnconfirmed(),"font persistence fault must be partial: "+kind+" "+mode+" "+key);
        require(!h.appearanceCommitRestart,"unconfirmed font persistence must suppress optional hard restart");
        require(Toast.messages.contains(h.getString(R.string.OBAppearanceSavePartial)),"uncertain font save uses generic persistence warning");
        equal(PREFS.applies,0,"checked font no async fallback");equal(PREFS.disk.get("unrelated"),17,"unrelated intact");
        if(mode.equals("COMMIT_FALSE")||mode.equals("AFTER_MEMORY_THROW")){
            equal(PREFS.memory.get(FAMILY),family,"Android failed commit may still update memory");
            equal(PREFS.disk.get(FAMILY),InterfaceFonts.DEFAULT,"failed commit is not durability");
            equal(InterfaceFonts.selected(),family,"cache reconciled with observed new memory after failure");
            if(kind.equals("local"))equal(InterfaceFonts.local(family).source,FIRST,"local cache follows observed stored path, not old face");
        }
        if(mode.equals("READBACK_WRONG")||mode.equals("MISSING_ON_ACK")||mode.equals("READ_THROW")){
            PREFS.mode=FaultPrefs.Mode.NONE;
            Object observed=PREFS.memory.get(FAMILY);int expected=observed instanceof Integer n&&n>=InterfaceFonts.DEFAULT&&n<=InterfaceFonts.LAST_FAMILY?n:InterfaceFonts.DEFAULT;
            equal(InterfaceFonts.selected(),expected,"cache eventually reflects actual observed raw selection after readback fault");
        }
        noReplay(h);
    }
    static void stale(String reason){
        reset(InterfaceFonts.CUSTOM);localFile(InterfaceFonts.CUSTOM,FIRST);
        Typeface first=InterfaceFonts.local(InterfaceFonts.CUSTOM);require(first!=null,"initial local face cached");
        if(reason.equals("missing"))File.remove(FIRST);else if(reason.equals("invalid"))File.backings.get(FIRST).valid=false;else if(reason.equals("too-short"))File.backings.get(FIRST).length=10;
        else if(reason.equals("replacement")){File.add(SECOND);PREFS.seed(LOCAL,SECOND);}else throw new AssertionError(reason);
        int loads=Typeface.loads;
        InterfaceFonts.ApplyResult outcome=InterfaceFonts.applyChecked(InterfaceFonts.CUSTOM,2,null);boolean result=outcome==InterfaceFonts.ApplyResult.APPLIED;
        if(reason.equals("replacement")){require(result,"valid replacement local path");equal(InterfaceFonts.local(InterfaceFonts.CUSTOM).source,SECOND,"fresh local apply loads observed replacement not stale cached face");require(Typeface.loads>loads,"local apply does fresh validation");}
        else {equal(outcome,InterfaceFonts.ApplyResult.REJECTED,"missing/invalid backing is known prewrite rejection");require(!result,"cached face cannot authorize a missing/invalid backing");equal(PREFS.commits,0,"missing source rejected before persistence");}
    }
    static void preview(String reason){
        reset(InterfaceFonts.DEFAULT);File.add(FIRST);File.add(SECOND);
        InterfaceFonts.Preview p=InterfaceFonts.previewForTest(FIRST);require(p!=null,"inert preview prepared");
        if(reason.equals("missing"))File.remove(FIRST);
        else if(reason.equals("invalid"))File.backings.get(FIRST).valid=false;
        else if(reason.equals("changed-bytes"))File.backings.get(FIRST).revision++;
        else if(reason.equals("occupied"))localFile(InterfaceFonts.CUSTOM,SECOND);
        else if(reason.equals("other-slot"))PREFS.seed(LOCAL+"1",FIRST);
        else if(reason.equals("false")){PREFS.mode=FaultPrefs.Mode.COMMIT_FALSE;PREFS.failKey=LOCAL;}
        else if(reason.equals("path-mismatch")){PREFS.mode=FaultPrefs.Mode.READBACK_WRONG;PREFS.failKey=LOCAL;}
        else if(reason.equals("path-missing")){PREFS.mode=FaultPrefs.Mode.MISSING_ON_ACK;PREFS.failKey=LOCAL;}
        else if(reason.equals("path-read")){PREFS.mode=FaultPrefs.Mode.READ_THROW;PREFS.failKey=LOCAL;}
        else if(reason.equals("edit-fault")){PREFS.mode=FaultPrefs.Mode.EDIT_THROW;PREFS.failKey=LOCAL;}
        else if(reason.equals("retry")){PREFS.mode=FaultPrefs.Mode.COMMIT_FALSE;PREFS.failKey=LOCAL;}
        else if(reason.equals("changed-at-commit")){PREFS.commitHook=()->File.backings.get(FIRST).revision++;}
        else if(reason.equals("removed-at-commit")){PREFS.commitHook=()->File.remove(FIRST);}
        else if(reason.equals("changed-at-refresh")){Theme.refreshHook=()->File.backings.get(FIRST).revision++;}
        int family=reason.equals("nonlocal")?InterfaceFonts.ROBOTO:InterfaceFonts.CUSTOM;
        InterfaceFonts.ApplyResult outcome=InterfaceFonts.applyChecked(family,2,p);boolean result=outcome==InterfaceFonts.ApplyResult.APPLIED;
        equal(result,reason.equals("success"),"checked preview result correct: "+reason);
        if(!result){boolean known=Set.of("missing","invalid","changed-bytes","occupied","nonlocal","other-slot").contains(reason);equal(outcome,known?InterfaceFonts.ApplyResult.REJECTED:InterfaceFonts.ApplyResult.UNCONFIRMED,"preview result classification");}
        if(reason.equals("retry")){PREFS.mode=FaultPrefs.Mode.NONE;require(InterfaceFonts.apply(family,2,p),"exact preview can retry same memory slot after uncertain commit");equal(PREFS.disk.get(LOCAL),FIRST,"retry durable local path");}
        if(reason.equals("changed-at-commit")||reason.equals("changed-at-refresh"))equal(InterfaceFonts.local(family).revision,1,"uncertain preview digest change cannot leave stale prepared face cached");
        if(reason.equals("path-mismatch"))equal(InterfaceFonts.local(family).source,SECOND,"wrong observed local path reconciles cache rather than stale preview");
        if(reason.equals("path-missing")||reason.equals("removed-at-commit"))require(InterfaceFonts.local(family)==null,"uncertain missing source clears imported cache");
        if(reason.equals("success")){require(InterfaceFonts.applyChecked(InterfaceFonts.CUSTOM+1,2,p)==InterfaceFonts.ApplyResult.REJECTED,"submitted preview cannot occupy another slot");equal(PREFS.disk.get(LOCAL),FIRST,"preview path durable");equal(InterfaceFonts.selected(),family,"preview selected");equal(InterfaceFonts.local(family).source,FIRST,"preview installs exact prepared file");require(InterfaceFonts.local(family)==p.face,"normal verified preview preserves prepared face identity");}
        if(reason.equals("missing")||reason.equals("invalid")||reason.equals("changed-bytes")||reason.equals("occupied")||reason.equals("nonlocal")||reason.equals("other-slot"))equal(PREFS.commits,0,"pre-admission rejection does not persist");
        p.discard();
        if(reason.equals("success")||reason.equals("false")||reason.equals("path-mismatch")||reason.equals("path-missing")||reason.equals("path-read")||reason.equals("retry")||reason.equals("changed-at-commit")||reason.equals("changed-at-refresh")||reason.equals("other-slot"))require(File.exists(FIRST),"possibly stored preview must not be deleted on uncertain receipt");
        if(reason.equals("invalid")||reason.equals("changed-bytes")||reason.equals("occupied")||reason.equals("nonlocal")||reason.equals("edit-fault"))require(!File.exists(FIRST),"known rejected unreferenced preview may be discarded");
    }
    static void rejected(String reason){
        OnboardingPreferenceDraft d=reset(InterfaceFonts.DEFAULT);
        d.font=reason.equals("bundled")?InterfaceFonts.BundledFont.INTER.id():InterfaceFonts.CUSTOM;d.dock=true;
        if(reason.equals("bundled"))Typeface.missingAsset=true;
        if(reason.equals("invalid-local")){localFile(InterfaceFonts.CUSTOM,FIRST);File.backings.get(FIRST).valid=false;}
        ApplyHost h=apply(d);
        require(h.appearanceCommitPartial&&h.personalization.didFontApplyFail()&&!h.personalization.didFontApplyUnconfirmed(),"known pre-admission font validation failure reported");
        require(Toast.messages.contains(h.getString(R.string.OBCouldNotApplyTheSelected)),"known rejection keeps specific font toast");
        require(h.appearanceCommitRestart,"rejected before preference write: independent verified dock restart remains safe");
        equal(PREFS.commits,0,"no font write on unavailable backing");
        noReplay(h);
    }
    static void hidden(){
        OnboardingPreferenceDraft d=reset(InterfaceFonts.CUSTOM);localFile(InterfaceFonts.CUSTOM,FIRST);
        d.style=STYLE_CLASSIC;d.font=InterfaceFonts.ROBOTO;ApplyHost h=apply(d);
        require(!h.appearanceCommitPartial,"Classic hides dormant font change");
        equal(PREFS.commits,0,"hidden font preference untouched");
        equal(PREFS.disk.get(FAMILY),InterfaceFonts.CUSTOM,"stored font retained");equal(InterfaceFonts.selected(),InterfaceFonts.DEFAULT,"Classic hides active font only");
    }
    static void invalid(){
        reset(InterfaceFonts.DEFAULT);
        for(int[] pair:new int[][]{{-1,0},{InterfaceFonts.LAST_FAMILY+1,0},{InterfaceFonts.DEFAULT,-1},{InterfaceFonts.DEFAULT,3}})equal(InterfaceFonts.applyChecked(pair[0],pair[1],null),InterfaceFonts.ApplyResult.REJECTED,"invalid input known prewrite rejection");
        equal(PREFS.commits,0,"invalid input no writes");
    }
    static void drift(String reason){
        OnboardingPreferenceDraft d=reset(InterfaceFonts.CUSTOM);localFile(InterfaceFonts.CUSTOM,FIRST);File.add(SECOND);
        Typeface first=InterfaceFonts.local(InterfaceFonts.CUSTOM);require(first!=null,"fixture cached previous local");
        // A staged draft can name a different initial family than current native state.
        d=new OnboardingPreferenceDraft(STYLE_MATERIAL,false,true,true,false,InterfaceFonts.DEFAULT);
        d.font=InterfaceFonts.CUSTOM;d.dock=true;
        Runnable mutate=()->{switch(reason){
            case "path":case "refresh-path":PREFS.memory.put(LOCAL,SECOND);break;
            case "missing-path":PREFS.memory.remove(LOCAL);break;
            case "missing-file":File.remove(FIRST);break;
            case "changed-file":case "refresh-file":File.backings.get(FIRST).revision++;File.backings.get(FIRST).stamp++;break;
            case "other-family":PREFS.memory.put(FAMILY,InterfaceFonts.ROBOTO);break;
            case "invalid-family":PREFS.memory.put(FAMILY,999);break;
            case "refresh-family":PREFS.memory.put(FAMILY,InterfaceFonts.ROBOTO);break;
            case "refresh-weight":PREFS.memory.put("weight_"+InterfaceFonts.CUSTOM,2);break;
            default:throw new AssertionError(reason);
        }};
        if(reason.startsWith("refresh-"))Theme.refreshHook=mutate;else PREFS.commitHook=mutate;
        ApplyHost h=apply(d);
        require(h.appearanceCommitPartial&&h.personalization.didFontApplyFail()&&h.personalization.didFontApplyUnconfirmed()&&!h.appearanceCommitRestart,"changed observed font source/selection cannot be confirmed: "+reason);
        if(reason.equals("path")||reason.equals("refresh-path"))equal(InterfaceFonts.local(InterfaceFonts.CUSTOM).source,SECOND,"cache reconciled to actually observed backing");
        if(reason.equals("changed-file")||reason.equals("refresh-file"))equal(InterfaceFonts.local(InterfaceFonts.CUSTOM).revision,1,"observed local file content reloaded, not cached previous revision");
        if(reason.equals("missing-path")||reason.equals("missing-file"))require(InterfaceFonts.local(InterfaceFonts.CUSTOM)==null,"no stale imported face after backing lost");
        if(reason.equals("other-family")||reason.equals("refresh-family"))equal(InterfaceFonts.selected(),InterfaceFonts.ROBOTO,"cache reconciles observed family");
        if(reason.equals("invalid-family"))equal(InterfaceFonts.selected(),InterfaceFonts.DEFAULT,"invalid raw family normalizes to default");
        noReplay(h);
    }
    static void explicitDefaultMissing(String reason){
        reset(InterfaceFonts.ROBOTO);PREFS.mode=FaultPrefs.Mode.MISSING_ON_ACK;PREFS.failKey=reason.equals("family")?FAMILY:"weight_"+InterfaceFonts.DEFAULT;
        require(!InterfaceFonts.apply(InterfaceFonts.DEFAULT,0,null),"missing raw "+reason+" cannot masquerade as default-valued confirmed write");
    }
    static void reentrant(String stage){
        OnboardingPreferenceDraft d=reset(InterfaceFonts.DEFAULT);d.font=InterfaceFonts.ROBOTO;d.dock=true;
        Runnable newer=()->require(InterfaceFonts.apply(InterfaceFonts.SERIF,2,null),"newer font choice commits during callback");
        if(stage.equals("commit"))PREFS.commitHook=newer;else Theme.refreshHook=newer;
        ApplyHost h=apply(d);
        require(h.appearanceCommitPartial&&h.personalization.didFontApplyUnconfirmed()&&!h.appearanceCommitRestart,"stale outer write never claims later font success");
        equal(PREFS.disk.get(FAMILY),InterfaceFonts.SERIF,"newer durable font not overwritten");
        equal(InterfaceFonts.selected(),InterfaceFonts.SERIF,"cache follows newer selection");noReplay(h);
    }
    static void unreadableCache(){
        OnboardingPreferenceDraft d=reset(InterfaceFonts.CUSTOM);localFile(InterfaceFonts.CUSTOM,FIRST);require(InterfaceFonts.local(InterfaceFonts.CUSTOM)!=null,"cached local before family read fault");
        d.font=InterfaceFonts.ROBOTO;d.dock=true;PREFS.mode=FaultPrefs.Mode.READ_THROW;PREFS.failKey=FAMILY;
        ApplyHost h=apply(d);
        require(h.appearanceCommitPartial&&h.personalization.didFontApplyUnconfirmed()&&!h.appearanceCommitRestart,"unknown observed family cannot confirm persistence");
        int clears=AndroidUtilities.clears,refreshes=Theme.refreshes;
        equal(InterfaceFonts.selected(),InterfaceFonts.CUSTOM,"while family remains unreadable keep last known selection");
        equal(AndroidUtilities.clears,clears,"continued unreadable lookup does not invalidate repeatedly");
        require(InterfaceFonts.pendingForTest(),"unknown raw family remains pending");
        PREFS.mode=FaultPrefs.Mode.NONE;
        equal(InterfaceFonts.selected(),InterfaceFonts.ROBOTO,"selection reacquires raw family after transient readback error");
        require(!InterfaceFonts.pendingForTest(),"successful raw observation retires pending recheck");
        equal(AndroidUtilities.clears,clears,"direct selected recovery does not mutate a possibly active cache mapping");
        equal(Theme.refreshes,refreshes,"selection recovery never refreshes Paints inline");
        Theme.refreshHook=()->{equal(InterfaceFonts.selected(),InterfaceFonts.ROBOTO,"deferred refresh sees recovered family");AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_REGULAR);};
        AndroidUtilities.drainPosted();
        equal(Theme.refreshes,refreshes+1,"deferred Paint refresh after recovery exactly once");
        equal(AndroidUtilities.clears,clears+1,"deferred recovered raw family invalidates cached typefaces once");
        equal(InterfaceFonts.selected(),InterfaceFonts.ROBOTO,"ordinary hot path now stable");equal(AndroidUtilities.clears,clears+1,"no repeated cache invalidation");
        require(InterfaceFonts.cachedImportedForTest()==null,"unknown raw family clears old imported face");
    }
    static void cacheRecovery(String reason){
        boolean local=reason.equals("mapping-local");
        OnboardingPreferenceDraft d=reset(local?InterfaceFonts.CUSTOM:InterfaceFonts.DEFAULT);
        if(local)localFile(InterfaceFonts.CUSTOM,FIRST);
        d.font=InterfaceFonts.SERIF;d.dock=true;PREFS.mode=FaultPrefs.Mode.READ_THROW;PREFS.failKey=FAMILY;
        ApplyHost h=apply(d);require(h.personalization.didFontApplyUnconfirmed()&&InterfaceFonts.pendingForTest(),"fixture leaves family read pending");
        Typeface stale=reason.endsWith("bold")?AndroidUtilities.bold():AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_REGULAR);
        require(stale!=Typeface.SERIF,"old cached typeface while selection unreadable");
        int clears=AndroidUtilities.clears,refreshes=Theme.refreshes;
        Theme.refreshHook=()->equal(AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_REGULAR),Typeface.SERIF,"deferred Paint refresh can safely reenter actual typeface lookup");
        if(reason.startsWith("mapping")){
            AndroidUtilities.mappingHook=()->{PREFS.mode=FaultPrefs.Mode.NONE;if(reason.equals("mapping-direct"))equal(InterfaceFonts.selected(),InterfaceFonts.SERIF,"direct nested read recovers raw family without synchronous clear");};
            Typeface during=AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM);
            if(reason.equals("mapping-direct")){
                equal(during,Typeface.SERIF,"explicit direct selected read can recover inside mapping without map mutation");
                require(!InterfaceFonts.pendingForTest()&&InterfaceFonts.clearPendingForTest(),"direct recovery only marks deferred clear");
            }else{
                require(during!=Typeface.SERIF,"raw read becomes available inside mapping; current lookup uses stable cached selection");
                require(InterfaceFonts.pendingForTest(),"mapping must not take pending recovery path");
            }
            equal(AndroidUtilities.clears,clears,"mapping callback must not mutate active Hashtable");
            equal(AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM),Typeface.SERIF,"next safe prelookup recovers and replaces stale mapping");
        }else{
            PREFS.mode=FaultPrefs.Mode.NONE;
            if(reason.startsWith("direct")){
                equal(InterfaceFonts.selected(),InterfaceFonts.SERIF,"direct selection recovers raw family safely");
                equal(AndroidUtilities.clears,clears,"direct recovery never clears Hashtable synchronously");
                require(InterfaceFonts.clearPendingForTest(),"direct recovery marks a clear for safe consumer");
                if(reason.equals("direct-hit"))equal(AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_REGULAR),Typeface.SERIF,"safe hit drains deferred invalidation before Handler");
                else if(reason.equals("direct-bold"))equal(AndroidUtilities.bold(),Typeface.SERIF,"safe bold drains deferred invalidation before Handler");
            }else if(reason.equals("bold")){
                equal(AndroidUtilities.bold(),Typeface.SERIF,"safe prelookup refreshes cached bold/medium typeface");
            }else if(reason.equals("hit")||reason.equals("deferred-refresh-throws")){
                equal(AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_REGULAR),Typeface.SERIF,"safe prelookup refreshes stale map cache hit");
            }else if(reason.equals("miss")){
                equal(AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM),Typeface.SERIF,"safe prelookup recovery occurs before real Hashtable.computeIfAbsent");
            }else throw new AssertionError(reason);
        }
        equal(Theme.refreshes,refreshes,"no synchronous Paint refresh in raw read/mapping/prelookup");
        equal(AndroidUtilities.posted.size(),1,"one deferred refresh even if prelookup already drained clear flag");
        if(reason.equals("deferred-refresh-throws"))Theme.throwRefresh=true;
        AndroidUtilities.drainPosted();
        equal(Theme.refreshes,refreshes+1,"deferred Paint refresh runs once even if cache already cleared");
        equal(AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_REGULAR),Typeface.SERIF,"posted fallback or prior lookup refreshes old cached font");
        equal(AndroidUtilities.clears,clears+1,"recovery invalidates cache once, delayed fallback no duplicate");require(!InterfaceFonts.clearPendingForTest(),"clear flag drained");
        require(AndroidUtilities.posted.isEmpty(),"reentrant cache lookup schedules no duplicate refresh");
        require(!InterfaceFonts.pendingForTest(),"recovery complete");noReplay(h);
    }
    static void recoverDuringPaint(boolean beforePaint){
        OnboardingPreferenceDraft d=reset(InterfaceFonts.DEFAULT);d.font=InterfaceFonts.SERIF;d.dock=true;
        PREFS.mode=FaultPrefs.Mode.READ_THROW;PREFS.failKey=FAMILY;
        Typeface[] paint=new Typeface[1];
        Theme.refreshHook=()->{
            if(beforePaint)PREFS.mode=FaultPrefs.Mode.NONE;
            paint[0]=AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_REGULAR);
            if(!beforePaint)PREFS.mode=FaultPrefs.Mode.NONE;
            // The very next refresh represents rebuilding the long-lived Paint.
            Theme.refreshHook=()->paint[0]=AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_REGULAR);
        };
        ApplyHost h=apply(d);
        require(h.personalization.didFontApplyUnconfirmed()&&!h.appearanceCommitRestart,"first unreadable receipt remains unconfirmed");
        equal(Theme.refreshes,1,"only the ordinary synchronous refresh ran before callback return");
        equal(paint[0]==Typeface.SERIF,beforePaint,"old paint only when family readable after paint assignment");
        require(!InterfaceFonts.pendingForTest(),"family recovered either by safe prelookup or final reconciliation");
        equal(InterfaceFonts.selected(),InterfaceFonts.SERIF,"actual family cache now current");
        equal(AndroidUtilities.posted.size(),1,"exactly one deferred Paint refresh, even if raw recovery occurs only at final reconciliation");
        int clears=AndroidUtilities.clears;
        AndroidUtilities.drainPosted();
        equal(paint[0],Typeface.SERIF,"deferred refresh repairs long-lived old Paint with observed current face");
        equal(Theme.refreshes,2,"one extra asynchronous Paint refresh");
        equal(AndroidUtilities.clears,clears,"already completed apply/prelookup clear never duplicated by Paint recovery");
        require(AndroidUtilities.posted.isEmpty(),"no duplicate refresh posts");noReplay(h);
    }
    static void discardUnreadable(){
        reset(InterfaceFonts.DEFAULT);File.add(FIRST);InterfaceFonts.Preview p=InterfaceFonts.previewForTest(FIRST);require(p!=null,"synthetic preview ready");
        PREFS.failKey=LOCAL;PREFS.mode=FaultPrefs.Mode.READ_ALWAYS_THROW;p.discard();require(File.exists(FIRST),"unknown ownership cannot delete preview");
        PREFS.mode=FaultPrefs.Mode.NONE;p.discard();require(!File.exists(FIRST),"known unreferenced unsubmitted preview may be discarded after recovery");
    }
    static void prepare(String kind)throws IOException{
        reset(InterfaceFonts.DEFAULT);byte[] bytes=new byte[28];bytes[1]=1;bytes[5]=1;
        if(kind.equals("invalid"))bytes[1]=0;
        if(kind.equals("tamper"))Typeface.loadHook=file->File.backings.get(file.name).revision++;
        try{
            InterfaceFonts.Preview p=InterfaceFonts.prepare(new ByteArrayInputStream(bytes));
            require(kind.equals("normal"),"invalid or changed source must reject during actual prepare");
            equal(InterfaceFonts.applyChecked(InterfaceFonts.CUSTOM,2,p),InterfaceFonts.ApplyResult.APPLIED,"actual prepared exact bytes accepted");
            require(InterfaceFonts.local(InterfaceFonts.CUSTOM)==p.face,"prepared validated face retained");
            p.discard();require(File.backings.size()==1,"stored actual prepared file not discarded");
        }catch(IOException expected){
            require(!kind.equals("normal"),"ordinary inert font header prepares");
            require(File.backings.isEmpty(),"failed actual prepare cleans only newly staged synthetic file");equal(PREFS.commits,0,"prepare never mutates font preferences");
        }
    }
    static void ioUnknown(){
        OnboardingPreferenceDraft d=reset(InterfaceFonts.DEFAULT);localFile(InterfaceFonts.CUSTOM,FIRST);File.backings.get(FIRST).throwOpen=true;
        d.font=InterfaceFonts.CUSTOM;d.dock=true;ApplyHost h=apply(d);
        require(h.appearanceCommitPartial&&h.personalization.didFontApplyUnconfirmed()&&!h.appearanceCommitRestart,"unexpected storage I/O failure is not validated rejection");
        equal(PREFS.commits,0,"I/O failure before commit has no preference writes");
    }
    static void refreshFailure(){
        OnboardingPreferenceDraft d=reset(InterfaceFonts.DEFAULT);d.font=InterfaceFonts.ROBOTO;d.dock=true;Theme.throwRefresh=true;
        ApplyHost h=apply(d);require(h.appearanceCommitPartial&&h.personalization.didFontApplyFail()&&h.personalization.didFontApplyUnconfirmed(),"live font refresh failure partial");
        require(!h.appearanceCommitRestart,"refresh callback error leaves final receipt uncertain, suppress hard restart");
        equal(PREFS.disk.get(FAMILY),InterfaceFonts.ROBOTO,"font durable despite live failure");noReplay(h);
    }
    public static void main(String[] args)throws IOException{String[] a=args[0].split(":");switch(a[0]){
        case "success":success(a[1]);break;case "fault":fault(a[1],a[2],a[3]);break;case "stale":stale(a[1]);break;
        case "preview":preview(a[1]);break;case "rejected":rejected(a[1]);break;case "hidden":hidden();break;case "invalid":invalid();break;case "refresh":refreshFailure();break;case "drift":drift(a[1]);break;case "default-missing":explicitDefaultMissing(a[1]);break;case "reentrant":reentrant(a[1]);break;case "io-unknown":ioUnknown();break;case "unreadable-cache":unreadableCache();break;case "discard-unreadable":discardUnreadable();break;case "recover-during-paint":recoverDuringPaint(a[1].equals("before"));break;case "cache":cacheRecovery(a[1]);break;case "prepare":prepare(a[1]);break;
        default:throw new AssertionError(args[0]);}}
}
interface SharedPreferences{
    Editor edit();int getInt(String key,int fallback);String getString(String key,String fallback);boolean contains(String key);
    interface Editor{Editor putInt(String k,int v);Editor putString(String k,String v);Editor remove(String k);boolean commit();void apply();}
}
class FaultPrefs implements SharedPreferences{
    enum Mode{NONE,EDIT_THROW,PUT_THROW,BEFORE_MEMORY_THROW,COMMIT_FALSE,AFTER_MEMORY_THROW,READ_THROW,READBACK_WRONG,MISSING_ON_ACK,READ_ALWAYS_THROW}
    final Map<String,Object> memory=new HashMap<>(),disk=new HashMap<>();Mode mode=Mode.NONE;String failKey;int commits,applies;Runnable commitHook;
    void reset(){memory.clear();disk.clear();mode=Mode.NONE;failKey=null;commits=applies=0;commitHook=null;}
    void seed(String k,Object v){memory.put(k,v);disk.put(k,v);}
    void checkRead(String k){if((mode==Mode.READ_ALWAYS_THROW||mode==Mode.READ_THROW&&commits>0)&&Objects.equals(k,failKey))throw new IllegalStateException("synthetic readback");}
    public int getInt(String k,int d){checkRead(k);return (Integer)memory.getOrDefault(k,d);}
    public String getString(String k,String d){checkRead(k);return (String)memory.getOrDefault(k,d);}
    public boolean contains(String k){checkRead(k);return memory.containsKey(k);}
    public Editor edit(){if(mode==Mode.EDIT_THROW)throw new IllegalStateException("synthetic edit");return new Edit();}
    final class Edit implements Editor{final Map<String,Object> staged=new HashMap<>();final Set<String> removed=new HashSet<>();
        Editor put(String k,Object v){if(mode==Mode.PUT_THROW&&Objects.equals(k,failKey))throw new IllegalStateException("synthetic put");staged.put(k,v);return this;}
        public Editor putInt(String k,int v){return put(k,v);}public Editor putString(String k,String v){return put(k,v);}public Editor remove(String k){removed.add(k);return this;}
        boolean fails(){return failKey!=null&&(staged.containsKey(failKey)||removed.contains(failKey));}
        void mutate(){if(fails()&&mode==Mode.BEFORE_MEMORY_THROW)throw new IllegalStateException("synthetic before memory");memory.putAll(staged);for(String k:removed)memory.remove(k);if(fails()&&mode==Mode.AFTER_MEMORY_THROW)throw new IllegalStateException("synthetic after memory");}
        public boolean commit(){commits++;mutate();if(fails()&&mode==Mode.COMMIT_FALSE)return false;
            if(fails()&&mode==Mode.MISSING_ON_ACK)memory.remove(failKey);
            disk.clear();disk.putAll(memory);
            if(fails()&&mode==Mode.READBACK_WRONG)memory.put(failKey,failKey.startsWith("local_face")?"face-2.font":Integer.valueOf(0));
            if(commitHook!=null){Runnable hook=commitHook;commitHook=null;hook.run();}
            return true;}
        public void apply(){applies++;mutate();}
    }
}
/** Inert fake File (not java.io.File) and synthetic sfnt header metadata.
 * Neither reads nor writes the filesystem; no fonts are rendered. */
class File{
    static final Map<String,Backing> backings=new HashMap<>();
    static class Backing{boolean valid=true,throwOpen;long length=28;int revision=0,stamp=0;byte[] supplied;}
    static int sequence;
    static void reset(){backings.clear();sequence=0;}
    static void add(String name){backings.put(name,new Backing());}
    static void remove(String name){backings.remove(name);}
    static boolean exists(String name){return backings.containsKey(name);}
    final String name;File(String name){this.name=name;}File(File folder,String name){this.name=name;}
    boolean isDirectory(){return name.equals("interface-fonts");}boolean mkdirs(){return true;}static File createTempFile(String prefix,String suffix,File dir){String name=prefix+(++sequence)+suffix;add(name);return new File(dir,name);}
    boolean isFile(){return exists(name);}boolean canRead(){return isFile();}long length(){return isFile()?backings.get(name).length:0;}String getName(){return name;}String getAbsolutePath(){return "synthetic-root/interface-fonts/"+name;}long lastModified(){return isFile()?1000+File.backings.get(name).stamp:0;}File getParentFile(){return new File("interface-fonts");}
    boolean delete(){return backings.remove(name)!=null;}
    @Override public boolean equals(Object other){return other instanceof File&&Objects.equals(name,((File)other).name);}
    @Override public int hashCode(){return name.hashCode();}
}
class MockFileInputStream extends ByteArrayInputStream{
    MockFileInputStream(File file)throws IOException{super(header(file));}
    static byte[] header(File file)throws IOException{if(file==null||!file.isFile())throw new IOException("synthetic missing backing");if(File.backings.get(file.name).throwOpen)throw new IOException("synthetic backing I/O failure");File.Backing state=File.backings.get(file.name);byte[] b=state.supplied!=null?state.supplied.clone():new byte[28];if(state.supplied==null&&state.valid){b[1]=1;b[5]=1;}b[27]=(byte)state.revision;return b;}
}
class FileOutputStream extends ByteArrayOutputStream{final File file;FileOutputStream(File f){file=f;}@Override public void close(){File.Backing b=File.backings.get(file.name);b.supplied=toByteArray();b.length=b.supplied.length;}}
class Typeface{
    static final int NORMAL=0,BOLD=1,ITALIC=2;static final Typeface DEFAULT=new Typeface("system-default"),SERIF=new Typeface("serif");
    static boolean missingAsset;static int loads;static java.util.function.Consumer<File> loadHook;
    final String source;final int revision;Typeface(String s){this(s,0);}Typeface(String s,int r){source=s;revision=r;}
    int getStyle(){return NORMAL;}
    static Typeface createFromAsset(Object assets,String name){if(missingAsset)throw new IllegalStateException("synthetic missing font asset");loads++;return new Typeface(name);}
    static Typeface create(Typeface face,int weight,boolean italic){return face;}
    static Typeface create(Typeface face,int style){return face;}
    static Typeface create(String name,int style){return new Typeface(name);}
    static Typeface createFromFile(File file){loads++;if(loadHook!=null){var hook=loadHook;loadHook=null;hook.accept(file);}return new Typeface(file.name,File.backings.get(file.name).revision);}
    static class Builder{final File file;Builder(File file){this.file=file;}Typeface build(){return createFromFile(file);}}
}
class Context{static final int MODE_PRIVATE=0;SharedPreferences getSharedPreferences(String name,int mode){return OnboardingFontPersistenceFixture.PREFS;}File getNoBackupFilesDir(){return new File("synthetic-root");}Object getAssets(){return null;}}
class ApplicationLoader{static Context applicationContext=new Context();}
class Build{static class VERSION{static final int SDK_INT=28;}static class VERSION_CODES{static final int P=28;}}
class FileLog{static int errors;static void e(Throwable error){errors++;}static void e(String error){errors++;}}
class AndroidUtilities{
    static final String TYPEFACE_RITALIC="italic",TYPEFACE_ROBOTO_MEDIUM_ITALIC="medium-italic",TYPEFACE_ROBOTO_EXTRA_BOLD="extra-bold",TYPEFACE_ROBOTO_MEDIUM="medium",TYPEFACE_ROBOTO_REGULAR="regular";
    static int clears;static Runnable clearHook,mappingHook;static Typeface mediumTypeface;
    static final ArrayDeque<Runnable> posted=new ArrayDeque<>();
    static final Hashtable<String,Typeface> typefaceCache=new CountingHashtable();
    static void resetForTest(){clearHook=mappingHook=null;typefaceCache.clear();mediumTypeface=null;clears=0;posted.clear();}
    static void runOnUIThread(Runnable task){posted.add(task);}static void drainPosted(){while(!posted.isEmpty())posted.remove().run();}
    /** Instrument only synthetic events at boundaries; real Hashtable
     * computeIfAbsent holds its monitor and detects modification inside mapping. */
    static class CountingHashtable extends Hashtable<String,Typeface>{
        @Override public synchronized void clear(){super.clear();clears++;if(clearHook!=null){Runnable h=clearHook;clearHook=null;h.run();}}
        @Override public synchronized Typeface computeIfAbsent(String key,Function<? super String,? extends Typeface> mapping){
            return super.computeIfAbsent(key,k->{if(mappingHook!=null){Runnable h=mappingHook;mappingHook=null;h.run();}return mapping.apply(k);});
        }
    }
    //PRODUCTION_TYPEFACE_CACHE
}
class SharedConfig{static boolean useSystemBoldFont=false;}
class NekoConfig{static final Flag typeface=new Flag();static class Flag{boolean Bool(){return false;}}}
class TypefaceHelper{static Typeface createTypeface(String path){return new Typeface("legacy:"+path);}static Typeface createTypefaceFromAsset(String path){return new Typeface("legacy:"+path);}static Typeface createTypeface(int weight,boolean italic){return new Typeface("system-bold");}}
// New platform-only custom fallback / variable renderer is separately tested with real fvar
// bytes. It is not part of this synthetic preference/edit receipt and cache fixture.
class InterfaceFontVariants {
    static Typeface face(File primary, File fallback, String options, int weight, boolean italic){return null;}
}
class InterfaceFonts{
    //PRODUCTION_FONT
    static void resetForTest(){current=-1;imported=null;selectionRecheckPending=false;recoveredTypefaceClearPending=false;}
    static boolean pendingForTest(){return selectionRecheckPending;}
    static boolean clearPendingForTest(){return recoveredTypefaceClearPending;}
    static Typeface cachedImportedForTest(){return imported;}
    static Preview previewForTest(String filename){try{File f=new File(directory(),filename);return new Preview(f,load(f),fontDigest(f));}catch(IOException e){return null;}}
}
class BuiltInFeatures{
    static int profileAvatarShape(){return 2;} static int composerButtonShape(){return 0;}
    static int profileAvatarPosition(){return 1;}
    static boolean commitOnboardingShapes(Integer a,Integer c,Integer p){throw new AssertionError("old draft wrote new settings");}

    static boolean redesign=true;
    static boolean redesignsEnabled(){return redesign;}
    static boolean commitAppearanceBooleans(Boolean a,Boolean b,Boolean c,Boolean d){if(a!=null)redesign=a;return true;}
}
class AppearanceConfig{static final Dock floatingDock=new Dock();static class Dock{boolean value;boolean setConfigBoolChecked(boolean v){value=v;return true;}}}
class MainTabsUiHelper{static boolean isFloatingDock(){return BuiltInFeatures.redesignsEnabled()&&AppearanceConfig.floatingDock.value;}}
class ChatCardStyle{static boolean setEnabledChecked(boolean v){return true;}}
class Theme{
    static int refreshes;static boolean throwRefresh;static Runnable refreshHook;static void refreshInterfaceFonts(){refreshes++;if(refreshHook!=null){Runnable h=refreshHook;refreshHook=null;h.run();}if(throwRefresh)throw new IllegalStateException("synthetic refresh");}
    static final int AUTO_NIGHT_TYPE_SYSTEM=3;static int selectedAutoNightType;
    static boolean setAutoNightThemeModeChecked(int mode){selectedAutoNightType=mode;return true;}
    static boolean isOnboardingThemeModeCurrent(int mode){return selectedAutoNightType==mode;}
    static void checkAutoNightThemeConditions(boolean force){}
    static boolean canApplyOnboardingTheme(){return true;}
    static class ThemeInfo{boolean isDark(){return false;}}
    static ThemeInfo getActiveTheme(){return new ThemeInfo();}static ThemeInfo getCurrentNightTheme(){return new ThemeInfo();}static ThemeInfo getCurrentTheme(){return new ThemeInfo();}static ThemeInfo getTheme(String key){return new ThemeInfo();}
    static boolean applyThemeCheckedForOnboarding(ThemeInfo info){return info!=null;}
}
class OnboardingPersonalization{
    private final OnboardingPreferenceDraft draft;private boolean applied,restartRequired,fontApplyFailed,fontApplyUnconfirmed,booleanApplyFailed,themeApplyFailed;
    OnboardingPersonalization(OnboardingPreferenceDraft d){draft=d;}boolean hasChanges(){return draft.hasChanges();}
    //PRODUCTION_APPLY
}
class ApplyHost{
    final OnboardingPersonalization personalization;boolean appearanceCommitAttempted,appearanceCommitPartial,appearanceCommitRestart;
    ApplyHost(OnboardingPersonalization p){personalization=p;}
    void save(boolean skipSetup){Object activity=this;
        //PRODUCTION_HOST
    }
    String getString(int resource){return "res-"+resource;}
}
class Toast{static final int LENGTH_LONG=1;static final List<String> messages=new ArrayList<>();final String text;Toast(String value){text=value;}static Toast makeText(Object ignored,String text,int duration){return new Toast(text);}void show(){messages.add(text);}}
class R{static class string{//RESOURCES
}}

class OnboardingMotionPanel { static boolean save(OnboardingPreferenceDraft.MotionChoices choices) { throw new AssertionError("old draft wrote animation choices"); } }

class OnboardingPlayerPanel { static boolean save(int selected) { throw new AssertionError("old draft wrote player style"); } }
class OnboardingMessageActionsPanel { static boolean save(String initial,String selected) { throw new AssertionError("old draft wrote menu options"); } }
