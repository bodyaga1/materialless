"""Public nickname preference is independent of ownership and fail-closed before its first read."""
from pathlib import Path
import os
import shutil
import subprocess
import pytest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/app/exteraless/badges"

def test_public_name_visibility_preferences(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    jars = sorted((Path(os.environ.get("GRADLE_USER_HOME", Path.home()/".gradle")) /
                   "caches/modules-2/files-2.1/org.json/json").glob("*/*/json-*.jar"))
    if not javac or not java or not jars:
        pytest.skip("JDK and org.json required")
    stubs = {
        "android/os/SystemClock.java": 'package android.os; public class SystemClock {public static long elapsedRealtime(){return 100;}}',
        "org/telegram/messenger/AndroidUtilities.java": 'package org.telegram.messenger; public class AndroidUtilities {public static void runOnUIThread(Runnable r){r.run();}}',
        "org/telegram/messenger/UserConfig.java": 'package org.telegram.messenger; public class UserConfig {public static int selectedAccount=1;public static long id=100;public static UserConfig getInstance(int a){return new UserConfig();}public long getClientUserId(){return id;}}',
        "app/exteraless/badges/BadgesRepository.java": '''package app.exteraless.badges;
import java.util.*;class BadgesRepository {
static final BadgesRepository INSTANCE=new BadgesRepository();
static final int MAX_PROFILE_SEALS=4;static int changes;
static boolean validClientUserId(long id){return id>0;}
List<SupporterBadge> collectionOf(long id){return List.of();}
SupporterBadge collectibleOf(long id,long display){return null;}
boolean transferOwnershipReady(){return false;}
void presentationChanged(){changes++;}
}''',
        "app/exteraless/premium/SharedLocalPremium.java": '''package app.exteraless.premium;
import org.json.*;import java.util.*;
public class SharedLocalPremium {
public interface GiftResult {void done(JSONObject data,String error);}
public static Deque<GiftResult> reads=new ArrayDeque<>(),writes=new ArrayDeque<>();
public static JSONObject body;
public static long after;
public static void requestSealPreferences(int a,long cursor,GiftResult r){after=cursor;reads.add(r);}
public static void selectSeal(int a,JSONObject b,GiftResult r){body=b;writes.add(r);}
}''',
        "app/exteraless/badges/NameVisibilityProbe.java": '''package app.exteraless.badges;
import org.json.*;import org.telegram.messenger.UserConfig;import app.exteraless.premium.SharedLocalPremium;
public class NameVisibilityProbe {
static int success, failure;
static void check(boolean b){if(!b)throw new AssertionError();}
static JSONObject page(boolean supported,JSONArray rows,Object after){
JSONObject d=new JSONObject().put("preferences",rows).put("after",after);
if(supported)d.put("name_visibility",true);
return d;
}
static JSONObject row(long id, boolean hidden){
JSONObject r=new JSONObject().put("telegram_user_id",id);
if(hidden)r.put("name_hidden",true);
return r;
}
static void read(JSONObject d){SharedLocalPremium.reads.remove().done(d,null);}
static void write(JSONObject d){SharedLocalPremium.writes.remove().done(d,null);}
static void select(long id,boolean hidden){SealPreferences.selectNameHidden(1,id,hidden,(d,e)->{if(d==null)failure++;else success++;});}
public static void main(String[] args){
check(!SealPreferences.namesReady() && !SealPreferences.showInName(100));
SealPreferences.refresh(true);
read(page(false,new JSONArray(),JSONObject.NULL));
check(SealPreferences.namesReady() && SealPreferences.showInName(100) && !SealPreferences.nameVisibilitySupported());
select(100,true);check(failure==1 && SharedLocalPremium.writes.isEmpty());
SealPreferences.refresh(true);
read(page(true,new JSONArray().put(row(100,true)),100));
check(!SealPreferences.nameVisibilitySupported()); // incomplete page never commits
check(SharedLocalPremium.after==100);
read(page(true,new JSONArray().put(row(101,false)),JSONObject.NULL));
check(SealPreferences.nameVisibilitySupported() && !SealPreferences.showInName(100) && SealPreferences.showInName(101));
select(101,true);check(failure==2 && SharedLocalPremium.writes.isEmpty());
select(100,false);check(Boolean.FALSE.equals(SharedLocalPremium.body.opt("name_hidden")));
write(new JSONObject().put("ok",true).put("name_hidden","false"));
check(failure==3 && SealPreferences.nameHidden(100));
select(100,false);
write(new JSONObject().put("ok",true).put("name_hidden",false));
check(success==1 && SealPreferences.showInName(100));
read(page(true,new JSONArray().put(row(100,false)),JSONObject.NULL));
SealPreferences.refresh(true); // old read still pending while a new choice is saved
select(100,true);
write(new JSONObject().put("ok",true).put("name_hidden",true));
check(success==2 && SealPreferences.nameHidden(100));
read(page(true,new JSONArray().put(row(100,false)),JSONObject.NULL));
check(SealPreferences.nameHidden(100)); // stale read rejected
SealPreferences.refresh(true);
read(page(false,new JSONArray(),JSONObject.NULL));
check(SealPreferences.nameHidden(100)); // old endpoint cannot reveal it
SealPreferences.refresh(true);
read(new JSONObject().put("name_visibility",true).put("preferences",new JSONArray()));
check(SealPreferences.nameHidden(100)); // missing terminator cannot reveal it
SealPreferences.refresh(true);
read(page(true,new JSONArray().put(row(100,false).put("name_hidden","true")),JSONObject.NULL));
check(SealPreferences.nameHidden(100));
select(100,false);UserConfig.id=101;
write(new JSONObject().put("ok",true).put("name_hidden",false));
check(failure==4 && SealPreferences.nameHidden(100));
UserConfig.id=100;
select(100,false);
write(new JSONObject().put("ok",true).put("name_hidden",false));
check(success==3 && SealPreferences.showInName(100));
read(page(true,new JSONArray().put(row(100,false)),JSONObject.NULL));
}
}
'''
    }
    for name, body in stubs.items():
        path = tmp_path / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(body)
    subprocess.run([javac, "-encoding", "UTF-8", "-cp", str(jars[-1]), "-d", str(tmp_path),
                    *map(str,tmp_path.rglob("*.java")), str(JAVA/"SealPreferences.java"), str(JAVA/"SupporterBadge.java")],check=True)
    subprocess.run([java,"-cp",os.pathsep.join([str(tmp_path),str(jars[-1])]),"app.exteraless.badges.NameVisibilityProbe"],check=True)
