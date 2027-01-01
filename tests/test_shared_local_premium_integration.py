"""Compile real SharedLocalPremium with deterministic Android/Tg/HTTP fakes; no socket access."""
from pathlib import Path
import shutil
import subprocess
import unittest
import tempfile
import textwrap
from xml.etree import ElementTree
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/premium"
STUBS={
'android/content/Context.java': '''
package android.content;
public class Context {
 public static final int MODE_PRIVATE=0;
 public final SharedPreferences preferences=new SharedPreferences();
 public SharedPreferences getSharedPreferences(String name,int mode){return preferences;}
}''',
'android/content/SharedPreferences.java': '''
package android.content;
import java.util.*;
public class SharedPreferences {
 private final Map<String,Object> data=new HashMap<>();
 public volatile String hookKey;public volatile Runnable afterCommit;public volatile boolean failAuthorityClear;public volatile boolean failEpochWrite;
 public synchronized boolean getBoolean(String k,boolean d){return data.containsKey(k)?(Boolean)data.get(k):d;}
 public synchronized long getLong(String k,long d){return data.containsKey(k)?(Long)data.get(k):d;}
 public synchronized String getString(String k,String d){return data.containsKey(k)?(String)data.get(k):d;}
 public synchronized Map<String,?> getAll(){return new HashMap<>(data);}
 public Editor edit(){return new Editor();}
 public class Editor {
  final Map<String,Object> writes=new HashMap<>();
  final Set<String> removals=new HashSet<>();
  public Editor putBoolean(String k,boolean v){writes.put(k,v);return this;}
  public Editor putLong(String k,long v){writes.put(k,v);return this;}
  public Editor putString(String k,String v){writes.put(k,v);return this;}
  public Editor remove(String k){removals.add(k);return this;}
  public boolean commit(){if((failAuthorityClear&&removals.stream().anyMatch(k->k.startsWith("appearance_session_")))
      ||(failEpochWrite&&writes.containsKey("appearance_review_epoch")))return false;
   synchronized(SharedPreferences.this){for(String k:removals)data.remove(k);data.putAll(writes);}
   Runnable hook=afterCommit;if(hook!=null&&writes.containsKey(hookKey)){afterCommit=null;hook.run();}return true;}
  public void apply(){commit();}
 }
}''',
'android/os/SystemClock.java': '''
package android.os;
public class SystemClock {public static long elapsedRealtime(){return System.nanoTime()/1000000;}}
''',
'org/json/JSONObject.java': r'''
package org.json;
import java.util.*;
import java.util.regex.*;
public class JSONObject {
 public static final Object NULL=new Object();
 private final Map<String,Object> fields=new LinkedHashMap<>();
 public JSONObject(){}
 public JSONObject(String source) {
  Matcher m=Pattern.compile("\"([^\"]+)\"\\s*:\\s*(\"[^\"]*\"|true|false|-?[0-9]+)").matcher(source);
  while(m.find()){
   String v=m.group(2);Object o=v.startsWith("\"")?v.substring(1,v.length()-1):
    v.equals("true")?Boolean.TRUE:v.equals("false")?Boolean.FALSE:Integer.valueOf(v);
   fields.put(m.group(1),o);
  }
  if(!source.trim().startsWith("{"))throw new IllegalArgumentException(source);
 }
 public JSONObject put(String k,Object v){fields.put(k,v);return this;}
 public int optInt(String k){return optInt(k,0);}
 public int optInt(String k,int d){Object x=fields.get(k);return x instanceof Number?((Number)x).intValue():d;}
 public String optString(String k,String d){Object x=fields.get(k);return x==null||x==NULL?d:String.valueOf(x);}
 public boolean optBoolean(String k){return Boolean.TRUE.equals(fields.get(k));}
 public Object opt(String k){return fields.get(k);}
 public String getString(String k){if(!fields.containsKey(k))throw new IllegalArgumentException(k);return String.valueOf(fields.get(k));}
 public String toString(){
  StringJoiner j=new StringJoiner(",","{","}");
  for(var e:fields.entrySet()){
   Object v=e.getValue();
   j.add("\""+e.getKey()+"\":"+(v==NULL||v==null?"null":v instanceof String?"\""+v+"\"":String.valueOf(v)));
  }
  return j.toString();
 }
}''',
'org/telegram/messenger/AndroidUtilities.java': '''
package org.telegram.messenger;
import java.util.concurrent.*;
public class AndroidUtilities {
 public static final BlockingQueue<Runnable> ui=new LinkedBlockingQueue<>();
 public static void runOnUIThread(Runnable r){ui.add(r);}
 public static void runOnUIThread(Runnable r,long delay){ui.add(r);}
}''',
'org/telegram/messenger/ApplicationLoader.java': '''
package org.telegram.messenger;
public class ApplicationLoader {public static final android.content.Context applicationContext=new android.content.Context();}
''',
'org/telegram/messenger/UserConfig.java': '''
package org.telegram.messenger;
import org.telegram.tgnet.TLRPC;
public class UserConfig {
 public static final int MAX_ACCOUNT_COUNT=3;
 private static final UserConfig[] items={new UserConfig(),new UserConfig(),new UserConfig()};
 public static UserConfig getInstance(int a){return items[a];}
 private volatile TLRPC.User user;
 public long getClientUserId(){TLRPC.User u=user;return u==null?0:u.id;}
 public TLRPC.User getCurrentUser(){return user;}
 public boolean isClientActivated(){return user!=null;}
 public void setUser(long id){if(id==0){user=null;return;}TLRPC.User u=new TLRPC.User();u.id=id;u.self=true;user=u;}
}''',
'org/telegram/messenger/MessagesController.java': '''
package org.telegram.messenger;
import org.telegram.tgnet.*;
public class MessagesController {
 public static final int UPDATE_MASK_EMOJI_STATUS=1;
 public static MessagesController getInstance(int a){return new MessagesController();}
 public static boolean isSupportUser(TLRPC.User u){return u.support;}
 public void putUser(TLRPC.User u,boolean fromCache){}
 public Object getInputPeer(long id){return id;}
 public void processUpdates(TLRPC.Updates u,boolean fromQueue){}
}''',
'org/telegram/messenger/DialogObject.java': '''
package org.telegram.messenger;
import org.telegram.tgnet.TLRPC;
public class DialogObject {
 public static long getEmojiStatusDocumentId(TLRPC.EmojiStatus status){return status==null?0:status.document_id;}
}''',
'org/telegram/messenger/NotificationCenter.java': '''
package org.telegram.messenger;
public class NotificationCenter {
 public static final int updateInterfaces=1;
 public static final int[] changes=new int[UserConfig.MAX_ACCOUNT_COUNT];
 private final int account;
 private NotificationCenter(int account){this.account=account;}
 public static NotificationCenter getInstance(int account){return new NotificationCenter(account);}
 public void postNotificationName(int id,int mask) {
  if(id==updateInterfaces && mask==MessagesController.UPDATE_MASK_EMOJI_STATUS)changes[account]++;
 }
}''',
'org/telegram/messenger/UserObject.java': '''
package org.telegram.messenger;
import org.telegram.tgnet.TLRPC;
public class UserObject {
 public static boolean isDeleted(TLRPC.User user){return user==null||user.deleted;}
}''',
'org/telegram/messenger/Utilities.java': '''
package org.telegram.messenger;
public class Utilities {public static final java.util.Random random=new java.util.Random(1);}
''',
'org/telegram/tgnet/TLObject.java': '''
package org.telegram.tgnet;
public class TLObject {public static final int FLAG_1=1,FLAG_7=128,FLAG_25=1<<25;}
''',
'org/telegram/tgnet/TLRPC.java': '''
package org.telegram.tgnet;
public class TLRPC {
 public static class User extends TLObject {
  public long id;public boolean bot,premium,support,deleted,self;public EmojiStatus emoji_status;
 }
 public static class EmojiStatus extends TLObject {public long document_id;}
 public static class TL_emojiStatus extends EmojiStatus {}
 public static class TL_contacts_resolveUsername extends TLObject {public String username;}
 public static class TL_contacts_resolvedPeer extends TLObject {public java.util.ArrayList<User> users=new java.util.ArrayList<>();}
 public static class TL_messages_sendMessage extends TLObject {public Object peer;public String message;public boolean no_webpage;public long random_id;}
 public static class Updates extends TLObject {}
 public static class TL_updateShortSentMessage extends Updates {public int flags,id,date,pts,pts_count,ttl_period;public boolean out;public Object entities;}
 public static class TL_updateShortMessage extends Updates {public int flags,id,date,pts,pts_count,ttl_period;public long user_id;public boolean out;public String message;public Object entities;}
}''',
'org/telegram/tgnet/ConnectionsManager.java': '''
package org.telegram.tgnet;
public class ConnectionsManager {
 public static int commands=0;
 public interface Delegate{void run(TLObject response,TLObject error);}
 public static ConnectionsManager getInstance(int a){return new ConnectionsManager();}
 public void sendRequest(TLObject q,Delegate d){
  if(q instanceof TLRPC.TL_contacts_resolveUsername){
   TLRPC.TL_contacts_resolvedPeer r=new TLRPC.TL_contacts_resolvedPeer();TLRPC.User bot=new TLRPC.User();
   bot.id=9270811972L;bot.bot=true;r.users.add(bot);d.run(r,null);
  } else if(q instanceof TLRPC.TL_messages_sendMessage){commands++;d.run(new TLRPC.Updates(),null);}
  else throw new AssertionError("Unexpected Telegram request");
 }
}''',
'tw/nekomimi/nekogram/NekoConfig.java': '''
package tw.nekomimi.nekogram;
public class NekoConfig {
 public static class Flag {private volatile boolean value;public boolean Bool(){return value;}public void setConfigBool(boolean b){value=b;}}
 public static final Flag localPremium=new Flag();
}''',
'xyz/nextalone/nagram/helper/LocalPeerColorHelper.java': '''
package xyz.nextalone.nagram.helper;
public class LocalPeerColorHelper{
 public static Integer getProfileColorId(org.telegram.tgnet.TLRPC.User u){return 1;}
 public static Long getProfileEmojiId(org.telegram.tgnet.TLRPC.User u){return 2L;}
}''',
'xyz/nextalone/nagram/helper/LocalEmojiStatusData.java': '''
package xyz.nextalone.nagram.helper;
public class LocalEmojiStatusData{
 private final long id;
 private final int until;
 LocalEmojiStatusData(long id,int until){this.id=id;this.until=until;}
 public Long getDocumentId(){return id;}public Integer getUntil(){return until;}
}''',
'xyz/nextalone/nagram/helper/LocalPremiumStatusHelper.java': '''
package xyz.nextalone.nagram.helper;
import java.util.HashMap;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import tw.nekomimi.nekogram.NekoConfig;
public class LocalPremiumStatusHelper{
 public static final HashMap<Long,LocalEmojiStatusData> localStatuses=new HashMap<>();
 public static boolean isLocalUser(long userId){
  for(int i=0;i<UserConfig.MAX_ACCOUNT_COUNT;i++){
   UserConfig account=UserConfig.getInstance(i);
   if(account.isClientActivated()&&account.getClientUserId()==userId)return true;
  }
  return false;
 }
 public static void setStatus(long userId,long documentId){setStatus(userId,documentId,0);}
 public static void setStatus(long userId,long documentId,int until){localStatuses.put(userId,new LocalEmojiStatusData(documentId,until));}
 public static LocalEmojiStatusData getStatus(TLRPC.User u){
  var status=u!=null&&isLocalUser(u.id)&&NekoConfig.localPremium.Bool()?localStatuses.get(u.id):null;
  return status!=null&&status.getUntil()!=0&&status.getUntil()<=System.currentTimeMillis()/1000?null:status;
 }
 public static Long getDocumentId(TLRPC.User u){var status=getStatus(u);return status==null?null:status.getDocumentId();}
 public static Long getStoredDocumentId(TLRPC.User u){
  var status=u!=null&&isLocalUser(u.id)?localStatuses.get(u.id):null;
  return status==null?null:status.getDocumentId();
 }
}''',
'org/telegram/messenger/R.java': '''
package org.telegram.messenger;
public class R { public static class string {
 public static final int MateriallessLocalReactionLinkTitle=1,MateriallessLocalReactionLinkText=2,
 MateriallessLocalReactionLinkAction=3,Cancel=4,MateriallessLocalPremiumLinkText=5,
 MateriallessLocalPremiumExistingLinkText=6,MateriallessLocalPremiumLinkChanged=7;
} public static class drawable {public static int msg_link=1;}}''',
'org/telegram/messenger/LocaleController.java': '''
package org.telegram.messenger;
public class LocaleController {public static String getString(int id){return switch(id){
 case R.string.MateriallessLocalPremiumExistingLinkText -> "No new bot command is needed";
 case R.string.MateriallessLocalPremiumLinkText -> "Link through the service bot";
 case R.string.MateriallessLocalPremiumLinkChanged -> "Appearance approval or account link changed";
 default -> "resource"+id;
};}}''',
'org/telegram/ui/ActionBar/BaseFragment.java': '''
package org.telegram.ui.ActionBar;
public class BaseFragment {
 public boolean isFinished,paused;public int account;
 public AlertDialog dialog;
 public Object getParentActivity(){return this;}
 public Object getResourceProvider(){return null;}
 public int getCurrentAccount(){return account;}
 public boolean isPaused(){return paused;}
 public void showDialog(AlertDialog dialog){this.dialog=dialog;}
}''',
'org/telegram/ui/ActionBar/AlertDialog.java': '''
package org.telegram.ui.ActionBar;
public class AlertDialog {
 public interface Click{void onClick(AlertDialog d,int which);}
 public String message;public Click positive;boolean dismissed;
 public void confirm(){if(!dismissed){dismissed=true;positive.onClick(this,1);}}
 public void cancel(){dismissed=true;}
 public static class Builder {
  AlertDialog d=new AlertDialog();
  public Builder(Object a,Object p){}
  public Builder setTitle(String s){return this;}
  public Builder setMessage(String s){d.message=s;return this;}
  public Builder setNegativeButton(String s,Click c){return this;}
  public Builder setPositiveButton(String s,Click c){d.positive=c;return this;}
  public AlertDialog create(){return d;}
 }
}''',
'org/telegram/ui/Components/BulletinFactory.java': '''
package org.telegram.ui.Components;
public class BulletinFactory {
 public static String last;
 public static BulletinFactory of(Object f){return new BulletinFactory();}
 public BulletinFactory createErrorBulletin(String text){last=text;return this;}
 public void show(){}
}''',
'app/exteraless/appearance/FloatingDockConfig.java': '''
package app.exteraless.appearance;
public class FloatingDockConfig {public static String tr(String ru,String en){return en;}}''',
'app/exteraless/features/BuiltInFeatures.java': '''
package app.exteraless.features;
public class BuiltInFeatures {
 public static int shape=2,position=1;public static boolean palette=false;
 public static int profileAvatarShape(){return shape;}
 public static int profileAvatarPosition(){return position;}
 public static boolean profileAvatarPalette(){return palette;}
 public static boolean expressive=true;
 public static boolean expressiveSettings(){return expressive;}
}''',
'app/exteraless/settingslist/ExpressiveActionSheet.java': '''
package app.exteraless.settingslist;
import org.telegram.ui.ActionBar.AlertDialog;
public class ExpressiveActionSheet extends AlertDialog {
 public static ExpressiveActionSheet createIconConfirmation(Object a,Object p,String title,int icon,String message,String cancel,String confirm,Runnable action){
  ExpressiveActionSheet sheet=new ExpressiveActionSheet();sheet.message=message;sheet.positive=(d,i)->action.run();return sheet;
 }
}''',
'app/exteraless/settingslist/AvatarFrameStyle.java': '''
package app.exteraless.settingslist;
public class AvatarFrameStyle {public static int current(){return AvatarFrameValues.DEFAULT;}}''',
'app/exteraless/settingslist/AvatarPhotoCrop.java': '''
package app.exteraless.settingslist;
public class AvatarPhotoCrop {public static AvatarPhotoCropValues read(){return AvatarPhotoCropValues.DEFAULT;}}''',
'app/exteraless/settingslist/ProfileStudioSettings.java': '''
package app.exteraless.settingslist;
public class ProfileStudioSettings {public static int read(int account,long peer){return ProfileStudioStyle.DEFAULT;}}''',
'app/exteraless/premium/SharedLocalPremiumIntegrationTest.java': '''
package app.exteraless.premium;
import android.content.SharedPreferences;
import org.telegram.messenger.*;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import tw.nekomimi.nekogram.NekoConfig;
import xyz.nextalone.nagram.helper.LocalPremiumStatusHelper;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;

public class SharedLocalPremiumIntegrationTest {
 static final long A=101,B=202,C=303;
 static final int ACCOUNT=0;
 static final SharedPreferences prefs=ApplicationLoader.applicationContext.preferences;
 static volatile String mode="ack";
 static volatile CountDownLatch putStarted, putRelease;
 static final List<String> calls=Collections.synchronizedList(new ArrayList<>());
 static final List<String> tokens=Collections.synchronizedList(new ArrayList<>());
 static final List<String> designBodies=Collections.synchronizedList(new ArrayList<>());
 static final Map<Long,String> publicDesignRows=new ConcurrentHashMap<>();
 static volatile CountDownLatch designPutStarted, designPutRelease;
 static final URLStreamHandler handler = new URLStreamHandler(){
  protected URLConnection openConnection(URL url) {
   if (!url.getHost().equals("materialless.bonanalama.workers.dev")) throw new AssertionError("Unexpected host");
   return new HttpURLConnection(url) {
    String response="{}";int code=200;
    ByteArrayOutputStream body=new ByteArrayOutputStream();
    public void connect(){}
    public boolean usingProxy(){return false;}
    public void disconnect(){}
    public OutputStream getOutputStream(){return body;}
    public int getResponseCode() throws IOException{
      String path=url.getPath();String method=getRequestMethod();
      calls.add(method+" "+path);tokens.add(getRequestProperty("Authorization"));
      if(path.equals("/v1/me/appearance")){
       if(method.equals("DELETE")){
        switch(mode){
         case "offline": throw new IOException("fake offline");
         case "unauthorized": code=401;response="{\\"error\\":\\"unauthorized\\"}";break;
         case "falseAck": response="{\\"ok\\":false}";break;
         case "empty": code=204;response="";break;
         default: response="{\\"ok\\":true}";
        }
       } else if(method.equals("PUT")){
        if(putStarted!=null){putStarted.countDown();try{if(!putRelease.await(4,TimeUnit.SECONDS))throw new IOException("latch");}catch(InterruptedException e){throw new IOException(e);}}
        if(mode.equals("put401")){code=401;response="{}";}
        else if(mode.equals("putOffline"))throw new IOException("fake PUT offline");
        else response="{\\"appearance_version\\":2}";
       } else throw new AssertionError(method);
      } else if(path.equals("/v1/me/profile-design")){
       if(method.equals("PUT")){
        designBodies.add(body.toString(StandardCharsets.UTF_8));
        if(designPutStarted!=null){designPutStarted.countDown();try{if(!designPutRelease.await(4,TimeUnit.SECONDS))throw new IOException("design latch");}catch(InterruptedException e){throw new IOException(e);}}
       }
       if(mode.equals("designOld")){code=404;response="{}";}
       else if(mode.equals("designOffline"))throw new IOException("offline design");
       else {
        long owner=getRequestProperty("Authorization").endsWith("-G")?909:808;
        if(!mode.equals("designReadbackMismatch")) {
         if(method.equals("PUT")) publicDesignRows.put(owner,body.toString(StandardCharsets.UTF_8));
         else publicDesignRows.remove(owner);
        }
        response="{\\"ok\\":true,\\"profile_design_version\\":1}";
       }
      } else if(path.equals("/v1/link/start")) response="{\\"code\\":\\"mock_code\\",\\"secret\\":\\"mock_secret\\"}";
      else if(path.equals("/v1/link/finish")) response=mode.equals("designLinkG") ? "{\\"token\\":\\"new-token-G\\"}" : "{\\"token\\":\\"new-token-A\\"}";
      else if(path.equals("/v1/profiles/4444")&&mode.equals("designMiss")){code=404;response="{}";}
      else if(path.equals("/v1/profiles/4444")) response="{\\"show_premium_icon\\":1,\\"emoji_status_id\\":5678,\\"design_style\\":64,\\"design_shape\\":2,\\"design_frame\\":167772160,\\"design_crop\\":20200,\\"design_palette\\":1,\\"design_hide_star\\":1}";
      else if(path.startsWith("/v1/profiles/")){
       expect(getRequestProperty("Authorization")==null,"public GET must not send token");
       String row=publicDesignRows.get(Long.parseLong(path.substring("/v1/profiles/".length())));
       if(mode.equals("designReadBlocked")){code=403; response="{}";}
       else if(row==null){code=404;response="{}";}else response=row;
      }
      else if(path.equals("/v1/seals/transfers/inbox")){code=401;response="{}";}
      else if(path.startsWith("/v1/seals/")) response="{\\"ok\\":true}";
      else throw new AssertionError("Unexpected path "+path);
      return code;
    }
    public InputStream getInputStream(){return new ByteArrayInputStream(response.getBytes(StandardCharsets.UTF_8));}
    public InputStream getErrorStream(){return getInputStream();}
   };
  }
 };
 static void expect(boolean b,String message){if(!b)throw new AssertionError(message);}
 static void pump(BooleanSupplier done)throws Exception{
  long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(6);
  while(!done.getAsBoolean()){
   if(System.nanoTime()>deadline)throw new AssertionError("UI callback timed out: "+calls);
   Runnable r=AndroidUtilities.ui.poll(30,TimeUnit.MILLISECONDS);if(r!=null)r.run();
  }
  for(Runnable r;(r=AndroidUtilities.ui.poll())!=null;)r.run();
 }
 static void known(long uid,String token,boolean published){
  prefs.edit().putString("token_"+uid,token).putBoolean("published_"+uid,published).apply();
 }
 static int count(String method,String path){synchronized(calls){return (int)calls.stream().filter(x->x.equals(method+" "+path)).count();}}
 static final String AP="/v1/me/appearance";
 static void drainWrites(int account)throws Exception{
  boolean[] flushed={false};
  SharedLocalPremium.selectSeal(account,new JSONObject(),(data,error)->flushed[0]=true);
  pump(()->flushed[0]);
 }
 static void checkLocalNameDecoration(){
  var userA=UserConfig.getInstance(0).getCurrentUser();
  var userB=UserConfig.getInstance(1).getCurrentUser();
  NekoConfig.localPremium.setConfigBool(true);
  LocalPremiumStatusHelper.setStatus(A,1111);
  LocalPremiumStatusHelper.setStatus(B,2222);
  var cached=new TLRPC.TL_emojiStatus();
  cached.document_id=1111;
  userA.emoji_status=cached;
  expect(SharedLocalPremium.nameStatus(userA)==cached&&SharedLocalPremium.showNameStar(userA),"visible Local Premium");
  SharedLocalPremium.setHideNameDecoration(0,true);
  expect(SharedLocalPremium.hideNameDecoration(A)&&!SharedLocalPremium.hideNameDecoration(B),"hide is per account");
  expect(SharedLocalPremium.nameStatus(userA)==null&&!SharedLocalPremium.showNameStar(userA),"hide local cached ornament and star");
  expect(SharedLocalPremium.nameStatus(userB).document_id==2222&&SharedLocalPremium.showNameStar(userB),"other account unchanged");
  expect(NotificationCenter.changes[0]==1&&NotificationCenter.changes[1]==1&&NotificationCenter.changes[2]==0,
          "refresh active account UI only");
  expect(userA.emoji_status==cached&&!userA.premium,"no mutation of Telegram state");
  userA.premium=true;
  expect(SharedLocalPremium.nameStatus(userA)==cached&&!SharedLocalPremium.showNameStar(userA)&&userA.premium,"hide presentation star, preserve real status and entitlement");
  userA.premium=false;
  SharedLocalPremium.setHideNameDecoration(0,false);
  expect(SharedLocalPremium.nameStatus(userA)==cached&&SharedLocalPremium.showNameStar(userA),"unhide restores decoration");
  // updateEmojiStatus also caches the local-only ornament in TLRPC.User. Disabling
  // Local Premium must not accidentally promote that orphaned value to server status.
  NekoConfig.localPremium.setConfigBool(false);
  expect(SharedLocalPremium.nameStatus(userA)==null&&!SharedLocalPremium.showNameStar(userA),"disabled Local Premium leaked stale cached status");
  expect(userA.emoji_status==cached&&!userA.premium,"disable does not mutate Telegram state");
  expect(SharedLocalPremium.nameStatus(userB)==null&&!SharedLocalPremium.showNameStar(userB),"other local fake ornaments disabled");
  userA.premium=true;
  expect(SharedLocalPremium.nameStatus(userA)==cached&&SharedLocalPremium.showNameStar(userA),"actual Premium continues to show with Local Premium disabled");
  userA.premium=false;
  var server=new TLRPC.TL_emojiStatus();
  server.document_id=3333;
  userA.emoji_status=server;
  expect(SharedLocalPremium.nameStatus(userA)==server,"unrelated server status preserved");
  userA.emoji_status=cached;
  NekoConfig.localPremium.setConfigBool(true);
  expect(SharedLocalPremium.nameStatus(userA)==cached&&SharedLocalPremium.showNameStar(userA),"reenabling restores locally selected decoration");
  LocalPremiumStatusHelper.setStatus(A,1111,1);
  expect(SharedLocalPremium.nameStatus(userA)==null,"expired local status does not remain in cached user");
  expect(SharedLocalPremium.showNameStar(userA),"expired emoji can still show the ordinary local star");
  var remote=new TLRPC.User();
  remote.id=C; remote.emoji_status=server;
  expect(SharedLocalPremium.nameStatus(remote)==server,"other users' genuine server status unchanged");
  expect(calls.isEmpty(),"reading and toggling a non-shared appearance must not publish");
  userA.emoji_status=null;
  LocalPremiumStatusHelper.localStatuses.clear();
 }
 static void checkPublicDesign()throws Exception{
  final long F=808, G=909;
  UserConfig.getInstance(0).setUser(F); UserConfig.getInstance(1).setUser(G);
  prefs.edit().putString("token_"+F,"design-token-F").putString("token_"+G,"design-token-G").commit();
  NekoConfig.localPremium.setConfigBool(false);
  mode="ack";
  boolean[] completed={false},result={false};
  var review=ProfileDesignSync.review(0);
  app.exteraless.features.BuiltInFeatures.shape=3;
  ProfileDesignSync.confirm(review,ok->{completed[0]=true;result[0]=ok;});
  expect(completed[0]&&!result[0]&&count("PUT","/v1/me/profile-design")==0,"stale design review cannot publish");
  review=ProfileDesignSync.review(0);
  prefs.edit().putString("token_"+F,"changed-design-token-F").commit();
  completed[0]=false;
  ProfileDesignSync.confirm(review,ok->{completed[0]=true;result[0]=ok;});
  expect(completed[0]&&!result[0]&&count("PUT","/v1/me/profile-design")==0,"review pinned session");
  completed[0]=false;mode="designOld";
  ProfileDesignSync.confirm(ProfileDesignSync.review(0),ok->{completed[0]=true;result[0]=ok;});
  pump(()->completed[0]);
  expect(!result[0]&&ProfileDesignSync.enabled(F)&&ProfileDesignSync.pending(F),"old server cannot confirm write");
  expect(ProfileDesignSync.lastFailure(F).equals("unsupported"),"specific unsupported server failure");
  mode="designReadbackMismatch";completed[0]=false;
  ProfileDesignSync.sync(0,F,ok->{completed[0]=true;result[0]=ok;});pump(()->completed[0]);
  expect(!result[0]&&ProfileDesignSync.pending(F)&&ProfileDesignSync.lastFailure(F).equals("readback")&&!ProfileDesignSync.verified(F),"ack without public row remains pending");
  mode="ack";completed[0]=false;
  ProfileDesignSync.sync(0,F,ok->{completed[0]=true;result[0]=ok;});pump(()->completed[0]);
  expect(result[0]&&!ProfileDesignSync.pending(F)&&!NekoConfig.localPremium.Bool()&&ProfileDesignSync.verified(F),"independent design opt-in readback verified");
  completed[0]=false;SharedLocalPremium.loadFresh(F,()->completed[0]=true);pump(()->completed[0]);
  expect(ProfileDesignSync.remote(F).equals(ProfileDesignSync.ownSnapshot(F)),"independent public viewer receives exact owner snapshot");
  mode="designReadBlocked";completed[0]=false;
  ProfileDesignSync.republish(0,F,ok->{completed[0]=true;result[0]=ok;});pump(()->completed[0]);
  expect(!result[0]&&ProfileDesignSync.pending(F)&&ProfileDesignSync.lastFailure(F).equals("blocked")&&SharedLocalPremium.hasGiftSession(0),"blocked public GET cannot revoke authorization session");
  mode="ack";
  int before=count("PUT","/v1/me/profile-design");
  completed[0]=false;ProfileDesignSync.republish(0,F,ok->{completed[0]=true;result[0]=ok;});pump(()->completed[0]);
  expect(result[0]&&count("PUT","/v1/me/profile-design")==before+1,"explicit retry republishes exactly reviewed owner design");
  before=count("PUT","/v1/me/profile-design");
  app.exteraless.features.BuiltInFeatures.shape=9;
  ProfileDesignSync.editOwn(1,F,d->d.withShape(10)); // wrong account
  ProfileDesignSync.resume(1);
  drainWrites(1);
  expect(ProfileDesignSync.ownSnapshot(F).shape()==3&&count("PUT","/v1/me/profile-design")==before,"global changes or another account cannot publish F's design");
  // In-flight opt-out: wait for old PUT and verify DELETE follows. Late PUT acknowledgement cannot restore sharing.
  designPutStarted=new CountDownLatch(1);designPutRelease=new CountDownLatch(1);
  ProfileDesignSync.editOwn(0,F,d->d.withShape(5));
  expect(designPutStarted.await(3,TimeUnit.SECONDS),"design PUT is in flight");
  ProfileDesignSync.disable(0,F,ignored->{});
  expect(!ProfileDesignSync.enabled(F)&&ProfileDesignSync.pendingRemoval(F),"persist opt-out before request completes");
  long deleteRevision=ProfileDesignSync.revision(F);
  ProfileDesignSync.saveStudio(0,F,ProfileDesignSync.own(0).withShape(6),ok->{expect(!ok,"pending legacy removal wins");});
  expect(ProfileDesignSync.pendingRemoval(F)&&ProfileDesignSync.revision(F)==deleteRevision
    &&ProfileDesignSync.ownSnapshot(F).shape()==6,"Studio Save preserves deletion intent while keeping new local design");
  designPutRelease.countDown();pump(()->!ProfileDesignSync.pendingRemoval(F));
  designPutStarted=null;designPutRelease=null;
  expect(!ProfileDesignSync.enabled(F)&&count("DELETE","/v1/me/profile-design")>=1,"late PUT cannot re-enable public design");
  expect(new JSONObject(designBodies.get(designBodies.size()-1)).optInt("design_shape")==5,"exact edited shape transmitted");
  var peer=new TLRPC.User();peer.id=4444;peer.premium=true;
  var status=new TLRPC.TL_emojiStatus();status.document_id=1234;peer.emoji_status=status;
  completed[0]=false;mode="designMiss";SharedLocalPremium.loadNameDecoration(peer,()->completed[0]=true);pump(()->completed[0]);
  expect(SharedLocalPremium.showNameStar(peer),"confirmed missing remote design");
  mode="ack";completed[0]=false;SharedLocalPremium.loadFresh(peer.id,()->completed[0]=true);pump(()->completed[0]);
  expect(!SharedLocalPremium.showNameStar(peer)&&SharedLocalPremium.nameStatus(peer)==status&&peer.premium,"remote real Premium hide presentation only");
  expect(ProfileDesignSync.remote(peer.id).shape()==2&&ProfileDesignSync.remote(peer.id).palette(),"fresh profile design after miss");
  peer.emoji_status=null;
  expect(SharedLocalPremium.nameStatus(peer)==null,"published hide also suppresses synthetic shared status");
  UserConfig.getInstance(2).setUser(5555);
  var alternate=new TLRPC.User();alternate.id=5555;alternate.self=false;
  completed[0]=false;SharedLocalPremium.loadNameDecoration(alternate,()->completed[0]=true);pump(()->completed[0]);
  expect(count("GET","/v1/profiles/5555")==1,"foreign view of alternate logged-in account still fetches public record");
  int priorReads=count("GET","/v1/profiles/"+F);
  SharedLocalPremium.loadNameDecoration(UserConfig.getInstance(0).getCurrentUser(),()->{throw new AssertionError("own load");});
  expect(count("GET","/v1/profiles/"+F)==priorReads,"own decoration does not fetch public record");
  UserConfig.getInstance(2).setUser(0);
  before=count("PUT","/v1/me/profile-design");
  completed[0]=false;ProfileDesignSync.republish(0,F,ok->{completed[0]=true;result[0]=ok;});
  expect(completed[0]&&!result[0]&&count("PUT","/v1/me/profile-design")==before,"republish cannot enable revoked design");
  ProfileDesignSync.resume(0);drainWrites(1);
  expect(!ProfileDesignSync.enabled(F)&&count("PUT","/v1/me/profile-design")==before,"old opt-out never auto-publishes on resume");
  int botRequests=count("POST","/v1/link/start");
  var saved=ProfileDesignSync.own(0).withShape(7);
  completed[0]=false;
  ProfileDesignSync.saveStudio(1,F,saved,ok->{completed[0]=true;result[0]=ok;});
  expect(completed[0]&&!result[0],"wrong owner cannot save Studio design");
  completed[0]=false;
  ProfileDesignSync.saveStudio(0,F,saved,ok->{completed[0]=true;result[0]=ok;});pump(()->completed[0]);
  expect(result[0]&&ProfileDesignSync.enabled(F)&&ProfileDesignSync.verified(F)
      &&ProfileDesignSync.ownSnapshot(F).equals(saved),"explicit Studio Save enables verified sharing");
  expect(count("POST","/v1/link/start")==botRequests&&!NekoConfig.localPremium.Bool(),"linked Studio Save has no bot command or Local Premium enable");
  expect(count("PUT","/v1/me/profile-design")==before+1,"Studio Save sends exactly one design");
  // A queued, older revision must not mark the new save verified or restore old preferences.
  designPutStarted=new CountDownLatch(1);designPutRelease=new CountDownLatch(1);
  ProfileDesignSync.saveStudio(0,F,saved.withShape(10),ok->{expect(!ok,"older save not current");});
  expect(designPutStarted.await(3,TimeUnit.SECONDS),"automatic Studio PUT in flight");
  ProfileDesignSync.saveStudio(0,F,saved.withShape(9),ignored->{});
  expect(!ProfileDesignSync.verified(F)&&ProfileDesignSync.ownSnapshot(F).shape()==9,"new Studio revision is pending");
  designPutRelease.countDown();
  pump(()->ProfileDesignSync.verified(F));
  designPutStarted=null;designPutRelease=null;
  expect(new JSONObject(designBodies.get(designBodies.size()-1)).optInt("design_shape")==9,"new save wins over old");
  // Unlinked Studio saves locally without sending a bot command or publication.
  prefs.edit().remove("token_"+G).commit();
  var unlinked=ProfileDesignSync.own(1).withShape(3);
  before=count("PUT","/v1/me/profile-design");
  completed[0]=false;
  ProfileDesignSync.saveStudio(1,G,unlinked,ok->{completed[0]=true;result[0]=ok;});
  expect(completed[0]&&!result[0]&&!ProfileDesignSync.enabled(G)&&ProfileDesignSync.ownSnapshot(G).equals(unlinked),
          "unlinked saves locally, no implicit enable");
  ProfileDesignSync.resume(1);drainWrites(0);
  expect(count("PUT","/v1/me/profile-design")==before&&count("POST","/v1/link/start")==botRequests,
          "unlinked design never sends bot command on save/resume");
  var pendingReview=ProfileDesignSync.review(1);
  ProfileDesignSync.saveStudio(1,G,unlinked.withShape(5),ignored->{});
  completed[0]=false;
  ProfileDesignSync.confirm(pendingReview,ok->{completed[0]=true;result[0]=ok;});
  expect(completed[0]&&!result[0]&&count("POST","/v1/link/start")==botRequests,"obsolete link prompt cannot authorize new revision");
  // The disclosed Studio Save tap now invokes this exact review directly, without a second dialog.
  int commandsBefore=ConnectionsManager.commands;
  mode="designLinkG";completed[0]=false;
  ProfileDesignSync.confirm(ProfileDesignSync.review(1),ok->{completed[0]=true;result[0]=ok;});
  pump(()->completed[0]);
  expect(result[0]&&ProfileDesignSync.verified(G)&&SharedLocalPremium.hasGiftSession(1)
      &&ProfileDesignSync.ownSnapshot(G).shape()==5,"saved design verified after one automatic link");
  expect(count("POST","/v1/link/start")==botRequests+1&&ConnectionsManager.commands==commandsBefore+1
      &&count("PUT","/v1/me/profile-design")==before+1&&!NekoConfig.localPremium.Bool(),
      "exactly one bot command and design PUT without enabling Local Premium");
  completed[0]=false;
  ProfileDesignSync.saveStudio(1,G,unlinked.withShape(7),ok->{completed[0]=true;result[0]=ok;});pump(()->completed[0]);
  expect(result[0]&&ProfileDesignSync.verified(G)&&ProfileDesignSync.ownSnapshot(G).shape()==7
      &&count("POST","/v1/link/start")==botRequests+1&&ConnectionsManager.commands==commandsBefore+1,
      "next save uses the existing link without another bot message");
 }
 public static void main(String[] args)throws Exception{
  try {
   // All https requests are intercepted in-process. No socket/real service link can be opened.
   URL.setURLStreamHandlerFactory(protocol -> {
    if(!protocol.equals("https"))throw new AssertionError("Unexpected protocol "+protocol);
    return handler;
   });
   UserConfig.getInstance(0).setUser(A);UserConfig.getInstance(1).setUser(B);
   checkLocalNameDecoration();
   known(A,"initial-token-A",true);known(C,"signed-out-C",true);
   NekoConfig.localPremium.setConfigBool(true);mode="offline";
   boolean[] completed={false},result={true};
   SharedLocalPremium.disableLocalPremium(0,ok->{completed[0]=true;result[0]=ok;});
   expect(!NekoConfig.localPremium.Bool()&&SharedLocalPremium.pendingRevocation(A),"persist intent immediately");
   pump(()->completed[0]);
   expect(!result[0]&&SharedLocalPremium.pendingRevocation(A),"offline DELETE stays pending");
   expect(SharedLocalPremium.otherPendingRevocations(A)&&SharedLocalPremium.pendingRevocation(C),"signed-out pending visible");
   expect(!tokens.contains("Bearer signed-out-C"),"do not use signed-out account credentials automatically");
   expect(SharedLocalPremium.hasGiftSession(0)&&ConnectionsManager.commands==0,"offline is not auth loss or relink");

   // Enabling local functionality in another account cannot erase A's pending removal.
   int[] changes={0};
   SharedLocalPremium.addStateListener(uid->{if(uid==A)changes[0]++;});
   NekoConfig.localPremium.setConfigBool(true);mode="unauthorized";
   SharedLocalPremium.resumeSync(1);pump(()->!SharedLocalPremium.busy(A));
   expect(SharedLocalPremium.pendingRevocation(A)&&!SharedLocalPremium.hasGiftSession(0),"401 loses token, not revocation intent");
   expect(changes[0]>0,"authentication/state change notifies visible settings");
   int before=count("DELETE",AP);
   SharedLocalPremium.resumeSync(1);
   expect(count("DELETE",AP)==before&&ConnectionsManager.commands==0,"no implicit relink with missing auth");
   completed[0]=false;SharedLocalPremium.activate(0,ok->{completed[0]=true;result[0]=ok;});
   expect(completed[0]&&!result[0]&&SharedLocalPremium.pendingRevocation(A),"normal activation cannot cancel removal");

   // Explicit gift-only relink recovers auth and retries DELETE, not PUT.
   mode="falseAck";completed[0]=false;
   SharedLocalPremium.linkForGifts(0,ok->{completed[0]=true;result[0]=ok;});
   pump(()->completed[0]&&!SharedLocalPremium.busy(A));
   expect(result[0]&&SharedLocalPremium.pendingRevocation(A),"false JSON acknowledgment stays pending");
   expect(ConnectionsManager.commands==1&&count("PUT",AP)==0&&SharedLocalPremium.hasGiftSession(0),"session-only relink did not publish");
   mode="empty";completed[0]=false;SharedLocalPremium.retryRevocation(0,ok->{completed[0]=true;result[0]=ok;});
   pump(()->completed[0]);
   expect(result[0]&&!SharedLocalPremium.pendingRevocation(A),"confirmed empty DELETE clears pending");

   // Opt out while authenticated PUT is in flight: prior reply cannot undo the decision.
   mode="ack";putStarted=new CountDownLatch(1);putRelease=new CountDownLatch(1);
   NekoConfig.localPremium.setConfigBool(true);completed[0]=false;
   SharedLocalPremium.activateAfterOptIn(0,ok->{completed[0]=true;result[0]=ok;});
   expect(putStarted.await(3,TimeUnit.SECONDS),"PUT is in flight");
   expect(prefs.getBoolean("maybe_published_"+A,false),"possible publication is recorded before authenticated PUT");
   SharedLocalPremium.disableLocalPremium(0,ok->{});
   expect(SharedLocalPremium.pendingRevocation(A),"optout while PUT in flight stores revocation");
   putRelease.countDown();
   pump(()->completed[0]&&!SharedLocalPremium.busy(A)&&!SharedLocalPremium.pendingRevocation(A));
   expect(!result[0]&&!SharedLocalPremium.enabled(A),"late PUT reply cannot re-enable sharing");
   expect(count("PUT",AP)==1&&ConnectionsManager.commands==1,"no auto republish or extra service bot command");

   // Local account-slot switch cancels queued authenticated request without clearing old valid token.
   NekoConfig.localPremium.setConfigBool(true);putStarted=new CountDownLatch(1);putRelease=new CountDownLatch(1);
   known(B,"token-B",false);
   SharedLocalPremium.activateAfterOptIn(1,ok->{});
   expect(putStarted.await(3,TimeUnit.SECONDS),"block writes with B PUT");
   completed[0]=false;String original=prefs.getString("token_"+A,"");
   SharedLocalPremium.selectSealShowcase(0,new JSONObject(),(data,error)->{
    completed[0]=true;expect("unauthorized".equals(error),"account-change result");
   });
   UserConfig.getInstance(0).setUser(404);
   putRelease.countDown();pump(()->completed[0]&&!SharedLocalPremium.busy(B));
   expect(original.equals(prefs.getString("token_"+A,"")),"local mismatch must not erase A's valid token");
   expect(count("POST","/v1/seals/showcases/me")==0,"no request after account switch");
   // A queued seal mutation cannot use a revoked/replaced session, even if the
   // account slot still points to the same Telegram user.
   UserConfig.getInstance(0).setUser(A);
   known(B,"token-B",false);
   putStarted=new CountDownLatch(1);putRelease=new CountDownLatch(1);
   SharedLocalPremium.activateAfterOptIn(1,ok->{});
   expect(putStarted.await(3,TimeUnit.SECONDS),"block writes before credential replacement");
   completed[0]=false;
   SharedLocalPremium.selectSealShowcase(0,new JSONObject(),(data,error)->{
    completed[0]=true;expect(data==null&&"unauthorized".equals(error),"session-change result");
   });
   known(A,"replacement-token-A",false);
   putRelease.countDown();pump(()->completed[0]&&!SharedLocalPremium.busy(B));
   expect(count("POST","/v1/seals/showcases/me")==0,"old token cannot send after rotation");
   // Actual dialog disclosure is bound to the exact session across click and the writes queue.
   UserConfig.getInstance(0).setUser(A);NekoConfig.localPremium.setConfigBool(true);known(A,"review-token-A",false);
   org.telegram.ui.ActionBar.BaseFragment fragment=new org.telegram.ui.ActionBar.BaseFragment();
   completed[0]=false;result[0]=true;
   LocalPremiumReactions.confirmLink(fragment,ok->{completed[0]=true;result[0]=ok;});
   expect(fragment.dialog.message.contains("No new bot command is needed"),"existing-session disclosure");
   expect(fragment.dialog instanceof app.exteraless.settingslist.ExpressiveActionSheet,"Expressive link review uses sheet");
   fragment.dialog.cancel();fragment.dialog.confirm();
   expect(!completed[0]&&!SharedLocalPremium.busy(A),"cancelled sheet cannot publish");
   app.exteraless.features.BuiltInFeatures.expressive=false;
   LocalPremiumReactions.confirmLink(fragment,ok->{completed[0]=true;result[0]=ok;});
   expect(!(fragment.dialog instanceof app.exteraless.settingslist.ExpressiveActionSheet),"classic link review still uses dialog");
   fragment.dialog.cancel();fragment.dialog.confirm();
   expect(!completed[0]&&!SharedLocalPremium.busy(A),"cancelled classic dialog cannot publish");
   app.exteraless.features.BuiltInFeatures.expressive=true;
   LocalPremiumReactions.confirmLink(fragment,ok->{completed[0]=true;result[0]=ok;});
   long beforeGeneration=prefs.getLong("share_generation_"+A,0);
   int beforeStarts=count("POST","/v1/link/start"),beforeCommands=ConnectionsManager.commands;
   // Clear the reviewed token only after the positive click and before its worker executes.
   putStarted=new CountDownLatch(1);putRelease=new CountDownLatch(1);
   SharedLocalPremium.activateAfterOptIn(1,ok->{});
   expect(putStarted.await(3,TimeUnit.SECONDS),"hold writes before reviewed activation");
   fragment.dialog.confirm();expect(SharedLocalPremium.busy(A),"reviewed activation queued");
   boolean[] denied={false};
   SharedLocalPremium.requestSealTransfers(0,"inbox",null,(data,error)->denied[0]=true);
   pump(()->denied[0]);expect(!SharedLocalPremium.hasGiftSession(0),"actual 401 clears reviewed token");
   putRelease.countDown();pump(()->completed[0]&&!SharedLocalPremium.busy(B));
   expect(!result[0]&&count("POST","/v1/link/start")==beforeStarts&&ConnectionsManager.commands==beforeCommands,
      "no-bot disclosure unexpectedly relinked after queued 401");
   expect(prefs.getLong("share_generation_"+A,0)==beforeGeneration&&!prefs.getBoolean("pending_publish_"+A,false),
      "stale review created new pending publication");
   expect("Appearance approval or account link changed".equals(org.telegram.ui.Components.BulletinFactory.last),"actionable session-changed message");

   // A changed but nonempty credential before confirmation must not publish with the replacement token.
   known(A,"review-token-A2",false);completed[0]=false;result[0]=true;
   LocalPremiumReactions.confirmLink(fragment,ok->{completed[0]=true;result[0]=ok;});
   known(A,"different-token-A",false);fragment.dialog.confirm();
   expect(completed[0]&&!result[0]&&!SharedLocalPremium.busy(A)&&prefs.getLong("share_generation_"+A,0)==beforeGeneration,
      "changed token was silently substituted for reviewed token");
   expect(count("POST","/v1/link/start")==beforeStarts&&ConnectionsManager.commands==beforeCommands,"changed-token click linked");

   // A newly reviewed existing token publishes normally without bot command.
   putStarted=null;putRelease=null;completed[0]=false;
   LocalPremiumReactions.confirmLink(fragment,ok->{completed[0]=true;result[0]=ok;});
   fragment.dialog.confirm();pump(()->completed[0]);
   expect(result[0]&&SharedLocalPremium.enabled(A)&&tokens.contains("Bearer different-token-A"),"reviewed existing session failed normal publication");
   expect(count("POST","/v1/link/start")==beforeStarts&&ConnectionsManager.commands==beforeCommands,"approved existing session linked");

   // A new explicit bot disclosure can link; a generic activation with missing auth cannot.
   prefs.edit().remove("token_"+A).commit();completed[0]=false;result[0]=true;
   SharedLocalPremium.activate(0,ok->{completed[0]=true;result[0]=ok;});
   expect(completed[0]&&!result[0]&&ConnectionsManager.commands==beforeCommands,"generic activation was allowed to relink");
   completed[0]=false;
   LocalPremiumReactions.confirmLink(fragment,ok->{completed[0]=true;result[0]=ok;});
   expect(fragment.dialog.message.contains("service bot"),"new link disclosure missing bot");
   fragment.dialog.confirm();pump(()->completed[0]);
   expect(result[0]&&SharedLocalPremium.hasGiftSession(0)&&count("POST","/v1/link/start")==beforeStarts+1
       &&ConnectionsManager.commands==beforeCommands+1,"explicit new linking consent failed");
   // A reviewed PUT can itself fail 401. Keep uncertainty/revocation evidence,
   // but gift-only relinking must never authorize the previous pending publish.
   String reviewedToken=prefs.getString("token_"+A,"");mode="put401";completed[0]=false;
   LocalPremiumReactions.confirmLink(fragment,ok->{completed[0]=true;result[0]=ok;});
   fragment.dialog.confirm();pump(()->completed[0]);
   expect(!result[0]&&!SharedLocalPremium.hasGiftSession(0)&&prefs.getBoolean("pending_publish_"+A,false)
      &&prefs.getBoolean("maybe_published_"+A,false)&&prefs.getBoolean("published_"+A,false),"401 erased possible published evidence");
   int failedPutCount=count("PUT",AP),commandsAt401=ConnectionsManager.commands;
   mode="ack";completed[0]=false;
   int linksAt401=count("POST","/v1/link/start");prefs.failAuthorityClear=true;
   SharedLocalPremium.linkForGifts(0,ok->{completed[0]=true;result[0]=ok;});pump(()->completed[0]);
   expect(!result[0]&&count("POST","/v1/link/start")==linksAt401&&ConnectionsManager.commands==commandsAt401,
      "relink proceeded without durable invalidation of prior appearance authority");
   prefs.failAuthorityClear=false;completed[0]=false;
   SharedLocalPremium.linkForGifts(0,ok->{completed[0]=true;result[0]=ok;});pump(()->completed[0]);
   // The mock service deliberately reissues the SAME token string, so merely
   // comparing digest without invalidating the old binding would regress.
   expect(result[0]&&reviewedToken.equals(prefs.getString("token_"+A,"")),"gift-only relink fixture token");
   SharedLocalPremium.resumeSync(0);drainWrites(0);
   expect(count("PUT",AP)==failedPutCount&&ConnectionsManager.commands==commandsAt401+1,
      "gift-only relink silently published failed reviewed appearance");
   expect(SharedLocalPremium.needsAppearanceReview(A)&&!SharedLocalPremium.enabled(A),"missing explicit appearance reauthorization status");

   // Explicitly reviewing the new current session restores sync; transient
   // same-session network failures retain exactly this authorization for retry.
   completed[0]=false;mode="putOffline";
   LocalPremiumReactions.confirmLink(fragment,ok->{completed[0]=true;result[0]=ok;});fragment.dialog.confirm();pump(()->completed[0]);
   int offlinePutCount=count("PUT",AP);
   expect(!result[0]&&SharedLocalPremium.hasGiftSession(0)&&!SharedLocalPremium.needsAppearanceReview(A),"transient failure lost valid retry authority");
   // Simulate reloading durable epoch evidence, not relying on the live cache.
   java.lang.reflect.Field liveEpoch=SharedLocalPremium.class.getDeclaredField("liveAppearanceReviewEpoch");
   liveEpoch.setAccessible(true);liveEpoch.set(null,null);
   mode="ack";SharedLocalPremium.resumeSync(0);drainWrites(0);
   expect(count("PUT",AP)==offlinePutCount+1&&SharedLocalPremium.enabled(A)&&ConnectionsManager.commands==commandsAt401+1,
      "same-session retry did not publish or sent another command");

   // Simulate process-style durable state followed by a credential/account
   // transition immediately after the activation commit, before any PUT.
   for(boolean slotChanged:new boolean[]{false,true}){
    int putCount=count("PUT",AP);completed[0]=false;
    LocalPremiumReactions.confirmLink(fragment,ok->{completed[0]=true;result[0]=ok;});
    prefs.hookKey="share_generation_"+A;
    prefs.afterCommit=()->{if(slotChanged)UserConfig.getInstance(0).setUser(404);
      else prefs.edit().putString("token_"+A,"different-after-save").commit();};
    fragment.dialog.confirm();pump(()->completed[0]);
    expect(!result[0]&&count("PUT",AP)==putCount,"stale after-save review dispatched PUT");
    UserConfig.getInstance(0).setUser(A);SharedLocalPremium.resumeSync(0);drainWrites(0);
    expect(count("PUT",AP)==putCount&&SharedLocalPremium.needsAppearanceReview(A)&&prefs.getBoolean("maybe_published_"+A,false),
        "stale after-save activation retained retry authority or lost privacy evidence");
   }

   // An upgraded old published/pending record has no exact session proof.
   // Keep old publication and DELETE evidence, but do not quietly bless its token.
   long legacy=505;UserConfig.getInstance(2).setUser(legacy);known(legacy,"legacy-token",true);
   int legacyPutCount=count("PUT",AP);SharedLocalPremium.resumeSync(2);drainWrites(2);
   expect(count("PUT",AP)==legacyPutCount&&SharedLocalPremium.needsAppearanceReview(legacy)&&prefs.getBoolean("published_"+legacy,false),"legacy published record auto-authorized");
   prefs.edit().putBoolean("pending_publish_"+legacy,true).putBoolean("maybe_published_"+legacy,true).commit();
   SharedLocalPremium.resumeSync(2);drainWrites(2);
   expect(count("PUT",AP)==legacyPutCount&&SharedLocalPremium.needsAppearanceReview(legacy)&&prefs.getBoolean("maybe_published_"+legacy,false),"legacy pending record auto-authorized");

   // An account change or opt-out after the existing-session review cannot be superseded.
   completed[0]=false;result[0]=true;
   LocalPremiumReactions.confirmLink(fragment,ok->{completed[0]=true;result[0]=ok;});
   UserConfig.getInstance(0).setUser(404);fragment.dialog.confirm();
   expect(completed[0]&&!result[0]&&ConnectionsManager.commands==commandsAt401+1,"stale account review accepted");
   UserConfig.getInstance(0).setUser(A);completed[0]=false;result[0]=true;
   LocalPremiumReactions.confirmLink(fragment,ok->{completed[0]=true;result[0]=ok;});
   mode="offline";boolean[] optedOut={false};
   SharedLocalPremium.disableLocalPremium(0,ok->optedOut[0]=true);pump(()->optedOut[0]);
   NekoConfig.localPremium.setConfigBool(true);fragment.dialog.confirm();
   expect(completed[0]&&!result[0]&&SharedLocalPremium.pendingRevocation(A)
      &&ConnectionsManager.commands==commandsAt401+1,"old dialog superseded opt-out");
   // Independent cross-review: a gift-linked account with no preceding
   // appearance state queues a first publish; global opt-out and a different
   // user's opt-in both happen while the writes queue is blocked.
   drainWrites(1);
   mode="ack";putStarted=new CountDownLatch(1);putRelease=new CountDownLatch(1);
   final long D=606;
   UserConfig.getInstance(2).setUser(D);
   prefs.edit().putString("token_"+D,"gift-session-D").commit();
   SharedLocalPremium.activateAfterOptIn(1,ok->{});
   expect(putStarted.await(3,TimeUnit.SECONDS),"hold shared writes for global optout fixture");
   fragment.account=2;completed[0]=false;result[0]=false;
   LocalPremiumReactions.confirmLink(fragment,ok->{completed[0]=true;result[0]=ok;});
   expect(fragment.dialog.message.contains("No new bot command is needed"),"first publication review on existing gift token");
   fragment.dialog.confirm();
   expect(SharedLocalPremium.busy(D)&&!prefs.getBoolean("pending_publish_"+D,false),"first appearance intent waiting");
   long generationBeforeOptOut=prefs.getLong("share_generation_"+D,0);
   long epochBeforeOptOut=prefs.getLong("appearance_review_epoch",0);
   SharedLocalPremium.disableLocalPremium(0,ok->{});
   expect(!NekoConfig.localPremium.Bool(),"Global opt-out");
   expect(prefs.getLong("share_generation_"+D,0)==generationBeforeOptOut,"fresh account opt-out generation unexpectedly advanced");
   NekoConfig.localPremium.setConfigBool(true);
   SharedLocalPremium.activateAfterOptIn(0,ok->{});
   putRelease.countDown();
   pump(()->completed[0]);
   expect(!result[0]&&!SharedLocalPremium.enabled(D)&&!tokens.contains("Bearer gift-session-D")
       &&!prefs.getBoolean("pending_publish_"+D,false),"queued first publication on gift-linked D survived global opt-out and opt-in for A");
   expect(prefs.getLong("appearance_review_epoch",0)>epochBeforeOptOut,"global epoch was not durably advanced");
   expect("Appearance approval or account link changed".equals(org.telegram.ui.Components.BulletinFactory.last),"global stale approval needs explicit review guidance");
   // A truly fresh D review after the other account's global opt-in still works normally.
   putStarted=null;putRelease=null;completed[0]=false;
   LocalPremiumReactions.confirmLink(fragment,ok->{completed[0]=true;result[0]=ok;});fragment.dialog.confirm();pump(()->completed[0]);
   expect(result[0]&&SharedLocalPremium.enabled(D)&&tokens.contains("Bearer gift-session-D"),"fresh D review not admitted in new global epoch");

   // A no-op-per-ID opt-out must also invalidate an unclicked first-time dialog.
   boolean[] allRemoved={false};SharedLocalPremium.disableLocalPremium(2,ok->allRemoved[0]=true);pump(()->allRemoved[0]);
   pump(()->!SharedLocalPremium.busy(A)&&!SharedLocalPremium.busy(B)&&!SharedLocalPremium.busy(D));
   NekoConfig.localPremium.setConfigBool(true);final long E=707;UserConfig.getInstance(2).setUser(E);
   prefs.edit().putString("token_"+E,"gift-session-E").commit();completed[0]=false;
   LocalPremiumReactions.confirmLink(fragment,ok->{completed[0]=true;result[0]=ok;});
   long epochBeforeNoop=prefs.getLong("appearance_review_epoch",0);
   long generationBeforeNoop=prefs.getLong("share_generation_"+E,0);
   SharedLocalPremium.disableLocalPremium(2,ok->{});
   expect(prefs.getLong("appearance_review_epoch",0)>epochBeforeNoop&&prefs.getLong("share_generation_"+E,0)==generationBeforeNoop,"no-op global opt-out did not invalidate reviews");
   NekoConfig.localPremium.setConfigBool(true);fragment.dialog.confirm();
   expect(completed[0]&&!result[0]&&!SharedLocalPremium.busy(E)&&!tokens.contains("Bearer gift-session-E"),"old unclicked first-time review revived after no-op global opt-out");
   // If the epoch cannot be persisted, a different-account opt-in must not
   // turn global mode back on over old durable appearance authority.
   prefs.failEpochWrite=true;SharedLocalPremium.disableLocalPremium(2,ok->{});
   NekoConfig.localPremium.setConfigBool(true);completed[0]=false;
   SharedLocalPremium.activateAfterOptIn(0,ok->{completed[0]=true;result[0]=ok;});
   expect(completed[0]&&!result[0]&&!NekoConfig.localPremium.Bool(),"reenabled over unpersisted global opt-out epoch");
   prefs.failEpochWrite=false;NekoConfig.localPremium.setConfigBool(true);completed[0]=false;
   SharedLocalPremium.activateAfterOptIn(0,ok->{completed[0]=true;result[0]=ok;});pump(()->completed[0]);
   expect(result[0]&&SharedLocalPremium.enabled(A),"recovered durable epoch did not accept fresh explicit opt-in");
   checkPublicDesign();
   System.out.println("SharedLocalPremium mock integration PASS");
   System.exit(0);
  } catch(Throwable t){t.printStackTrace();System.exit(1);}
 }
}'''
}

@unittest.skipUnless(shutil.which("java") and shutil.which("javac"), "JDK required")
class SharedLocalPremiumIntegrationTests(unittest.TestCase):
    def test_existing_link_disclosure_and_reauthorization_resources(self):
        res = ROOT.parents[3] / "res"
        for path, no_command, changed, retry, command in (
            ("values/strings.xml", "No new bot command", "No bot command was sent", "Open linking again", "one command"),
            ("values-ru-rRU/strings_oe.xml", "Повторная команда боту не нужна", "Команда боту не отправлена", "Откройте привязку снова", "одну команду"),
        ):
            entries = {item.attrib.get("name"): item.text for item in ElementTree.parse(res / path).getroot()}
            self.assertIn(no_command, entries["MateriallessLocalPremiumExistingLinkText"])
            self.assertIn(changed, entries["MateriallessLocalPremiumLinkChanged"])
            self.assertIn(retry, entries["MateriallessLocalPremiumLinkChanged"])
            self.assertIn(command, entries["MateriallessLocalPremiumLinkText"])
        settings = (ROOT.parents[0] / "settings/MateriallessSettingsActivity.java").read_text()
        self.assertIn("SharedLocalPremium.needsAppearanceReview", settings)
        self.assertIn("Previously shared appearance may still be visible", settings)
        self.assertIn("Ранее опубликованное оформление может оставаться доступным", settings)

    def test_acknowledged_removal_authentication_and_inflight_publication(self):
        with tempfile.TemporaryDirectory(prefix="materialless-f-mock-") as tmp:
            tmp = Path(tmp)
            out = tmp / "classes"
            out.mkdir()
            files = []
            for name, source in STUBS.items():
                target = tmp / name
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_text(textwrap.dedent(source), encoding="utf-8")
                files.append(str(target))
            # Exercise the actual production confirmation method with UI-only stubs,
            # not a duplicate implementation of the disclosure/click contract.
            confirmation = java_block((ROOT / "LocalPremiumReactions.java").read_text(), "public static void confirmLink(")
            target = tmp / "app/exteraless/premium/LocalPremiumReactions.java"
            target.write_text("package app.exteraless.premium;\nimport org.telegram.messenger.*;\n"
                              "import org.telegram.ui.ActionBar.*;\nimport org.telegram.ui.Components.BulletinFactory;\n"
                              "import tw.nekomimi.nekogram.NekoConfig;\nclass LocalPremiumReactions {\n" + confirmation + "\n}")
            files.append(str(target))
            files.extend(str(ROOT / f) for f in (
                "SharedLocalPremium.java", "SharedAppearanceCache.java", "AppearanceShareIntent.java", "ProfileDesignSync.java"
            ))
            settingslist = ROOT.parent / "settingslist"
            files.extend(str(settingslist / name) for name in ("PublicProfileDesign.java", "ProfileStudioStyle.java", "AvatarFrameValues.java", "AvatarPhotoCropValues.java"))
            files.append(str(ROOT.parent / "features/AvatarShapeIds.java"))
            subprocess.run(
                ["javac", "-encoding", "UTF-8", "-d", str(out), *files],
                check=True, timeout=30,
            )
            subprocess.run(
                ["java", "-cp", str(out), "app.exteraless.premium.SharedLocalPremiumIntegrationTest"],
                check=True, timeout=25,
            )


if __name__ == "__main__":
    unittest.main()
