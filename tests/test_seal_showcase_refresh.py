"""Compile the real Android showcase cache with deterministic transport and UI-clock stubs."""
import os
import shutil
import subprocess
from pathlib import Path

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"


def test_showcase_refresh_ui_is_bounded_and_does_not_rebuild_tiles():
    screen = (JAVA / "app/exteraless/badges/SealCollectionActivity.java").read_text()
    sync = (JAVA / "app/exteraless/badges/SealShowcases.java").read_text()
    premium = (JAVA / "app/exteraless/premium/SharedLocalPremium.java").read_text()
    card = (JAVA / "app/exteraless/badges/ProfileSealCollectionCard.java").read_text()
    assert "SealShowcases.addListener(refreshListener)" in java_block(card, "protected void onAttachedToWindow()")
    assert "SealShowcases.removeListener(refreshListener)" in java_block(card, "protected void onDetachedFromWindow()")
    assert "removeAllViews" not in java_block(card, "private void updateStatus()")
    render = java_block(screen, "private void render(boolean force)")
    status = java_block(screen, "private void updateRefreshUi()")
    refresh = java_block(screen, "private void refreshCollection()")
    assert "SealShowcases.addListener(refreshListener)" in screen
    assert "SealShowcases.removeListener(refreshListener)" in screen
    assert "SealTransferLedger.addListener(refreshListener)" in screen
    assert "SealTransferLedger.removeListener(refreshListener)" in screen
    assert "SealShowcases.refresh(true)" in refresh and "SealPreferences.refresh(true)" in refresh
    assert "SealTransferLedger.refresh(true)" in refresh and "BadgesRepository.INSTANCE.refresh((ok, message)" in refresh
    assert "refreshButton.setEnabled(!refreshing)" in status and "SealShowcases.State.FAILED" in status
    assert "removeAllViews" not in status and "render(" not in status
    assert render.index("updateRefreshUi();") < render.index("content.removeAllViews()")
    assert "AndroidUtilities.runOnUIThread(read.timeout, READ_TIMEOUT_MS)" in sync
    assert "AndroidUtilities.cancelRunOnUIThread(read.timeout)" in sync
    assert "sealShowcaseReads" in premium and 'path.startsWith("/v1/seals/showcases?")' in premium


def test_actual_showcase_pagination_failure_timeout_and_write_race(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    jar = os.environ.get("MATERIALLESS_ORG_JSON_JAR")
    if not jar:
        jars = sorted((Path(os.environ.get("GRADLE_USER_HOME", Path.home()/".gradle")) /
                       "caches/modules-2/files-2.1/org.json/json").glob("*/*/json-*.jar"))
        jar = str(jars[-1]) if jars else None
    if not javac or not java or not jar:
        pytest.skip("JDK and org.json required")
    stubs = {
        "android/os/SystemClock.java": """
package android.os;
public class SystemClock {public static long now = 100; public static long elapsedRealtime(){return now;}}
""",
        "org/telegram/messenger/AndroidUtilities.java": """
package org.telegram.messenger;
import java.util.*;
public class AndroidUtilities {
    public static final List<Runnable> timers = new ArrayList<>();
    public static void runOnUIThread(Runnable r){r.run();}
    public static void runOnUIThread(Runnable r,long delay){timers.add(r);}
    public static void cancelRunOnUIThread(Runnable r){timers.remove(r);}
    public static void timeout(){if(timers.size()!=1)throw new AssertionError(timers.size());timers.remove(0).run();}
}
""",
        "org/telegram/messenger/UserConfig.java": """
package org.telegram.messenger;
public class UserConfig {
    public static int selectedAccount=1;
    public static long id=100;
    public static UserConfig getInstance(int a){return new UserConfig();}
    public long getClientUserId(){return id;}
}
""",
        "app/exteraless/badges/BadgesRepository.java": """
package app.exteraless.badges;
import java.time.*;import java.util.*;
class BadgesRepository {
    static final BadgesRepository INSTANCE=new BadgesRepository();
    static final SupporterBadge A=new SupporterBadge(1,LocalDate.of(2026,1,1));
    static final SupporterBadge B=new SupporterBadge(SupporterBadge.Kind.ORBIT,2,LocalDate.of(2026,1,1));
    static int changes;
    static boolean transferReady=true;
    boolean transferOwnershipReady(){return transferReady;}
    List<SupporterBadge> collectionOf(long id){return id==100?List.of(A,B):List.of();}
    static boolean validClientUserId(long id){return id>0;}
    void presentationChanged(){changes++;}
}
""",
        "app/exteraless/premium/SharedLocalPremium.java": """
package app.exteraless.premium;
import org.json.*;import java.util.*;
public class SharedLocalPremium {
    public interface GiftResult {void done(JSONObject d,String e);}
    public record Request(int account,long cursor,GiftResult callback){}
    public static final List<Request> reads=new ArrayList<>();
    public static GiftResult write;
    public static JSONObject body;
    public static void requestSealShowcases(int a,long cursor,GiftResult r){reads.add(new Request(a,cursor,r));}
    public static void selectSealShowcase(int a,JSONObject b,GiftResult r){body=b;write=r;}
    public static Request take(){return reads.remove(0);}
}
""",
        "app/exteraless/badges/ShowcaseRefreshProbe.java": """
package app.exteraless.badges;
import java.util.*;
import org.json.*;
import org.telegram.messenger.*;
import android.os.SystemClock;
import app.exteraless.premium.SharedLocalPremium;
import static app.exteraless.premium.SharedLocalPremium.*;
class ShowcaseRefreshProbe {
    static void check(boolean b){if(!b)throw new AssertionError();}
    static JSONObject page(Object after,JSONObject... rows)throws Exception {
        JSONArray array=new JSONArray();for(JSONObject row:rows) array.put(row);
        return new JSONObject().put("showcases",array).put("after",after);
    }
    static JSONObject row(long id, boolean hidden, SupporterBadge badge)throws Exception{
        return new JSONObject().put("telegram_user_id",id).put("rows",1)
            .put("captions",new JSONArray().put(badge.caption())).put("hidden",hidden).put("orbit",false);
    }
    static void checkState(SealShowcases.State state){check(SealShowcases.state()==state);}
    public static void main(String[] args)throws Exception {
        var a=BadgesRepository.A;var b=BadgesRepository.B;
        var states=new ArrayList<SealShowcases.State>();
        Runnable listener=()->states.add(SealShowcases.state());
        SealShowcases.addListener(listener);
        SealShowcases.refresh();checkState(SealShowcases.State.LOADING);
        take().callback().done(null,"http_403");checkState(SealShowcases.State.FAILED);check(!SealShowcases.ready());
        check(states.equals(List.of(SealShowcases.State.LOADING,SealShowcases.State.FAILED)));
        SealShowcases.refresh();check(reads.isEmpty()); // automatic failure backoff
        SealShowcases.refresh(true);take().callback().done(null,"not_found");
        checkState(SealShowcases.State.FAILED);check(!SealShowcases.ready()); // no hidden-default disclosure on API 404
        SealShowcases.refresh(true);var first=take();
        check(first.cursor()==0&&first.account()==1);
        first.callback().done(page(100,row(100,true,a)),null);
        check(!SealShowcases.ready()); // no partial publication
        UserConfig.selectedAccount=2;
        var second=take();check(second.cursor()==100&&second.account()==1);
        second.callback().done(page(JSONObject.NULL,row(101,false,b)),null);
        checkState(SealShowcases.State.READY);check(SealShowcases.ready());
        check(SealShowcases.choice(100).hidden());
        check(SealShowcases.visible(List.of(a,b),SealShowcases.choice(100)).isEmpty());
        int changes=BadgesRepository.changes;
        SealShowcases.refresh(true);take().callback().done(page(100,row(100,false,b)),null);
        take().callback().done(new JSONObject().put("showcases",new JSONArray()),null);
        checkState(SealShowcases.State.FAILED);check(SealShowcases.choice(100).hidden());
        check(BadgesRepository.changes==changes);
        SealShowcases.refresh(true);var late=take();
        SealShowcases.refresh(true);check(reads.isEmpty()); // one flight at a time
        AndroidUtilities.timeout();checkState(SealShowcases.State.FAILED);
        SealShowcases.refresh(true);var good=take();
        late.callback().done(page(JSONObject.NULL,row(100,false,b)),null);
        checkState(SealShowcases.State.LOADING);check(SealShowcases.choice(100).hidden());
        good.callback().done(page(JSONObject.NULL,row(100,true,a),row(101,false,b)),null);
        checkState(SealShowcases.State.READY);check(BadgesRepository.changes==changes); // no visual rebuild for equal snapshot
        SealShowcases.refresh(true);var stale=take();
        SealShowcases.select(1,100,1,List.of(b),true,false,null,(d,e)->check(d!=null));
        write.done(new JSONObject(body.toString()).put("ok",true),null);
        check(SealShowcases.choice(100).captions().equals(List.of(b)));
        var afterSave=take();
        stale.callback().done(page(JSONObject.NULL,row(100,false,a)),null);
        check(SealShowcases.choice(100).hidden()); // closed old attempt cannot undo acknowledged hide
        afterSave.callback().done(null,"network");
        checkState(SealShowcases.State.FAILED);check(SealShowcases.choice(100).captions().equals(List.of(b)));
        SealShowcases.select(1,100,1,List.of(a),false,false,null,(d,e)->check(d==null));
        write.done(null,"unauthorized");check(SealShowcases.choice(100).hidden());
        SealShowcases.select(1,100,1,List.of(a),false,false,null,(d,e)->check(d==null));
        UserConfig.id=101;write.done(new JSONObject(body.toString()).put("ok",true),null);
        check(SealShowcases.choice(100).hidden());
        UserConfig.id=100;
        SealShowcases.refresh(true);take().callback().done(page(JSONObject.NULL,row(100,false,b)),null);
        checkState(SealShowcases.State.READY);check(!SealShowcases.choice(100).hidden());
        // An explicit orbit choice is independent of one-row showcase and hidden status.
        SealShowcases.select(1,100,1,List.of(b),true,true,List.of(a,b),(d,e)->check(d!=null));
        check(body.getJSONArray("captions").length()==1 && body.getJSONArray("orbit_captions").length()==2);
        write.done(new JSONObject(body.toString()).put("ok",true),null);
        check(SealShowcases.visible(List.of(a,b),SealShowcases.choice(100)).isEmpty());
        check(SealShowcases.orbitSelectedOwned(List.of(a,b),SealShowcases.choice(100)).equals(List.of(a,b)));
        check(SealShowcases.orbitSelectedOwned(List.of(b),SealShowcases.choice(100)).equals(List.of(b)));
        take().callback().done(page(JSONObject.NULL,row(100,true,b).put("orbit",true)
                .put("orbit_captions",new JSONArray().put(a.caption()).put(b.caption()))),null);
        // A write that omits an independent selection preserves the server's previously saved choice.
        SealShowcases.select(1,100,1,List.of(a),false,true,null,(d,e)->check(d!=null));
        check(!body.has("orbit_captions"));
        write.done(new JSONObject(body.toString()).put("ok",true)
                .put("orbit_captions",new JSONArray().put(b.caption())),null);
        check(SealShowcases.orbitSelectedOwned(List.of(a,b),SealShowcases.choice(100)).equals(List.of(b)));
        take().callback().done(page(JSONObject.NULL,row(100,false,a).put("orbit",true)
                .put("orbit_captions",new JSONArray().put(b.caption()))),null);
        // Missing ACK is not success; an explicitly empty orbit differs from legacy fallback.
        SealShowcases.select(1,100,1,List.of(a),false,true,List.of(),(d,e)->check(d==null));
        write.done(new JSONObject().put("ok",true).put("rows",1).put("captions",new JSONArray().put(a.caption()))
                .put("hidden",false).put("orbit",true),null);
        check(SealShowcases.choice(100).orbitCaptions().equals(List.of(b)));
        SealShowcases.select(1,100,1,List.of(a),false,true,List.of(),(d,e)->check(d!=null));
        write.done(new JSONObject(body.toString()).put("ok",true),null);
        check(SealShowcases.orbitSelectedOwned(List.of(a,b),SealShowcases.choice(100)).isEmpty());
        take().callback().done(page(JSONObject.NULL,row(100,false,a).put("orbit",true).put("orbit_captions",new JSONArray())),null);
        // Never allow an unowned selection, duplicate kind or expired transfer proof to publish.
        var oldWrite=write;
        SealShowcases.select(1,100,1,List.of(a),false,true,List.of(new SupporterBadge(42,a.since)),(d,e)->check(d==null));
        SealShowcases.select(1,100,1,List.of(a),false,true,List.of(a,a),(d,e)->check(d==null));
        BadgesRepository.transferReady=false;
        SealShowcases.select(1,100,1,List.of(a),false,true,List.of(b),(d,e)->check(d==null));
        check(write==oldWrite);
        BadgesRepository.transferReady=true;
        int events=states.size();SealShowcases.removeListener(listener);
        SealShowcases.refresh(true);take().callback().done(null,"network");check(states.size()==events);
        check(AndroidUtilities.timers.isEmpty());
    }
}
""",
    }
    sources=[]
    for relative,text in stubs.items():
        path=tmp_path/relative;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text)
        sources.append(str(path))
    sources += [str(JAVA/"app/exteraless/badges"/name) for name in ("SealShowcases.java","SupporterBadge.java")]
    subprocess.run([javac,"-encoding","UTF-8","-cp",jar,"-d",str(tmp_path),*sources],check=True,timeout=30)
    subprocess.run([java,"-cp",os.pathsep.join((str(tmp_path),jar)),"app.exteraless.badges.ShowcaseRefreshProbe"],check=True,timeout=30)
