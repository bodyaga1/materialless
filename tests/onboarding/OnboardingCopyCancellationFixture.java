package app.exteraless.onboarding;

import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.zip.*;

/** Real bounded copy/extraction and worker state with ordinary inert archive data.
 * No plugin code is parsed/installed/executed; fake installer returns receipts. */
public class OnboardingCopyCancellationFixture {
    static final long WAIT=5_000, MAX_BATCH=128L*1024*1024;
    static final byte[] A=payload(25_000,13), B=payload(20_000,71), PLAIN=payload(21_000,9);
    // Ordinary valid manifest with whitespace, to exercise multiple read chunks.
    static final String MANIFEST="{\"format\":\"exteraless-plugins\",\"version\":1,\"plugins\":[{\"id\":\"alpha\",\"file\":\"plugins/alpha.plugin\"},{\"id\":\"beta\",\"file\":\"plugins/beta.py\"}]}"+" ".repeat(12_000);
    static final byte[] MANIFEST_BYTES=MANIFEST.getBytes(StandardCharsets.UTF_8);
    static Context context;
    static File sessionPath;
    static void check(boolean v,String m){if(!v)throw new AssertionError(m);}
    static void equal(Object a,Object b,String m){if(!Objects.equals(a,b))throw new AssertionError(m+": actual="+a+" expected="+b);}
    static byte[] payload(int size,int seed){byte[] b=new byte[size];for(int i=0;i<size;i++)b[i]=(byte)(seed+i%47);return b;}
    interface Checked {void run() throws Exception;}
    interface Condition {boolean ready() throws Exception;}
    static void until(Condition c,String reason)throws Exception{long end=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(WAIT);while(!c.ready()){check(System.nanoTime()<end,reason);Thread.sleep(1);}}
    static void waitLatch(CountDownLatch latch,String reason)throws Exception{check(latch.await(WAIT,TimeUnit.MILLISECONDS),reason);}
    static void ioFailure(Checked c,String reason)throws Exception {try{c.run();throw new AssertionError(reason);}catch(IOException expected){}}
    static Object budget()throws Exception {Class<?> c=Class.forName(OnboardingPluginImport.class.getName()+"$Budget");Constructor<?> ctor=c.getDeclaredConstructor();ctor.setAccessible(true);return ctor.newInstance();}
    static long charged(Object budget)throws Exception{Field f=budget.getClass().getDeclaredField("consumed");f.setAccessible(true);return f.getLong(budget);}
    static void charged(Object budget,long value)throws Exception{Field f=budget.getClass().getDeclaredField("consumed");f.setAccessible(true);f.setLong(budget,value);}
    // The fallback invokes exact old 4-argument functions for a reproducible RED
    // witness. Current production uses the 5-arg cooperative overload.
    static Object invoke(String name,Class<?>[] types,Object[] args,BooleanSupplier mayCopy)throws Exception{
        Method method;
        Class<?>[] guarded=Arrays.copyOf(types,types.length+1);guarded[types.length]=BooleanSupplier.class;
        Object[] values=Arrays.copyOf(args,args.length+1);values[args.length]=mayCopy;
        try{method=OnboardingPluginImport.class.getDeclaredMethod(name,guarded);}
        catch(NoSuchMethodException old){method=OnboardingPluginImport.class.getDeclaredMethod(name,types);values=args;}
        method.setAccessible(true);
        try{return method.invoke(null,values);}catch(InvocationTargetException e){Throwable cause=e.getCause();if(cause instanceof Exception)throw (Exception)cause;if(cause instanceof Error)throw (Error)cause;throw e;}
    }
    static void copy(InputStream in,OutputStream out,long limit,Object budget,BooleanSupplier active)throws Exception{
        invoke("copyBounded",new Class<?>[]{InputStream.class,OutputStream.class,long.class,budget.getClass()},new Object[]{in,out,limit,budget},active);
    }
    @SuppressWarnings("unchecked") static List<Object> extract(File zip,File dir,int remaining,Object budget,BooleanSupplier active)throws Exception{
        return (List<Object>)invoke("extractBackup",new Class<?>[]{File.class,File.class,int.class,budget.getClass()},new Object[]{zip,dir,remaining,budget},active);
    }
    static File candidateFile(Object c)throws Exception{Field f=c.getClass().getDeclaredField("file");f.setAccessible(true);return (File)f.get(c);}
    static String candidateId(Object c)throws Exception{Field f=c.getClass().getDeclaredField("expectedId");f.setAccessible(true);return (String)f.get(c);}
    static File archive(File dir)throws Exception{
        File f=new File(dir,"ordinary.plugins.zip");try(ZipOutputStream out=new ZipOutputStream(new FileOutputStream(f))){
            add(out,"manifest.json",MANIFEST_BYTES);add(out,"plugins/alpha.plugin",A);add(out,"plugins/beta.py",B);
        }return f;
    }
    static void add(ZipOutputStream out,String n,byte[] b)throws IOException{out.putNextEntry(new ZipEntry(n));out.write(b);out.closeEntry();}
    static void copyFault(String reason)throws Exception {
        AtomicBoolean active=new AtomicBoolean(!reason.equals("pre-stop"));Object budget=budget();int[] reads={0},writes={0};
        byte[] source=payload(19_000,8);ByteArrayInputStream raw=new ByteArrayInputStream(source);
        InputStream input=new FilterInputStream(raw){@Override public int read(byte[] b,int off,int len)throws IOException{
            reads[0]++;int n=reason.equals("zero-read")?0:in.read(b,off,len);
            if(reason.equals("post-read")&&reads[0]==1||reason.equals("second-read")&&reads[0]==2||reason.equals("eof")&&n==-1||reason.equals("budget-stop"))active.set(false);
            return n;
        }};
        ByteArrayOutputStream data=new ByteArrayOutputStream();OutputStream output=new OutputStream(){public void write(int b){throw new AssertionError("expected bounded chunk write");}public void write(byte[] b,int off,int n){writes[0]++;data.write(b,off,n);if(reason.equals("write-stop"))active.set(false);}};
        long limit=reason.equals("limit")?100:source.length;
        if(reason.equals("budget")||reason.equals("budget-stop"))charged(budget,MAX_BATCH-100);
        if(reason.equals("valid")){copy(input,output,limit,budget,active::get);equal(data.size(),source.length,"normal exact limit");check(Arrays.equals(data.toByteArray(),source),"same bytes");equal(charged(budget),(long)source.length,"positive bytes charged once");equal(reads[0],4,"three chunks plus EOF");return;}
        ioFailure(()->copy(input,output,limit,budget,active::get),"stop/failure must interrupt bounded copy");
        int expectedReads,expectedWrites,expectedBytes;long expectedCharge;
        switch(reason){
            case "pre-stop":expectedReads=expectedWrites=expectedBytes=0;expectedCharge=0;break;
            case "post-read":expectedReads=1;expectedWrites=expectedBytes=0;expectedCharge=8192;break;
            case "second-read":expectedReads=2;expectedWrites=1;expectedBytes=8192;expectedCharge=16384;break;
            case "eof":expectedReads=4;expectedWrites=3;expectedBytes=source.length;expectedCharge=source.length;break;
            case "write-stop":expectedReads=1;expectedWrites=1;expectedBytes=8192;expectedCharge=8192;break;
            case "limit":expectedReads=1;expectedWrites=expectedBytes=0;expectedCharge=8192;break;
            case "budget":case "budget-stop":expectedReads=1;expectedWrites=expectedBytes=0;expectedCharge=MAX_BATCH-100;break;
            case "zero-read":expectedReads=1;expectedWrites=expectedBytes=0;expectedCharge=0;break;
            default:throw new AssertionError(reason);
        }
        equal(reads[0],expectedReads,"no further read after observed stop/failure");equal(writes[0],expectedWrites,"no returned chunk write after observed stop/failure");equal(data.size(),expectedBytes,"output stops at exact boundary");equal(charged(budget),expectedCharge,"actual positive reads charged even if canceled; budget refusal never overflows");
    }
    static void archiveFault(File temp,String reason)throws Exception{
        File dir=new File(temp,"session");check(dir.mkdir(),"isolated session");sessionPath=dir;File prior=new File(dir,"prior.plugin");Files.write(prior.toPath(),PLAIN);
        File zip=archive(temp);Object budget=budget();AtomicBoolean active=new AtomicBoolean(!reason.equals("pre-stop"));
        Hook.match=switch(reason){case "zip-open"->"zip-open";case "enumerate"->"enumerate:1";case "manifest-open"->"open:manifest.json";case "manifest-read"->"read:manifest.json:1";case "manifest-eof"->"eof:manifest.json";case "parse"->"parse";case "first-open"->"open:plugins/alpha.plugin";case "first-read"->"read:plugins/alpha.plugin:1";case "first-eof"->"eof:plugins/alpha.plugin";case "second-read"->"read:plugins/beta.py:1";case "second-close"->"close:plugins/beta.py";case "zip-close"->"zip-close";default->"";};
        Hook.action=()->active.set(false);Hook.failZipClose=reason.equals("close-failure");
        if(reason.equals("valid")){
            List<Object> candidates=extract(zip,dir,2,budget,active::get);equal(candidates.size(),2,"complete normal archive returns both candidates");
            equal(candidateId(candidates.get(0)),"alpha","manifest order and expected id retained");equal(candidateId(candidates.get(1)),"beta","second id retained");
            check(Arrays.equals(Files.readAllBytes(candidateFile(candidates.get(0)).toPath()),A),"first exact bytes");check(Arrays.equals(Files.readAllBytes(candidateFile(candidates.get(1)).toPath()),B),"second exact bytes");
            equal(charged(budget),(long)MANIFEST_BYTES.length+A.length+B.length,"complete archive budget exactly actual expanded bytes");return;
        }
        // Observe actual stream boundary and cleanup: even a partially copied
        // current archive must not erase the earlier unrelated candidate.
        ioFailure(()->extract(zip,dir,2,budget,active::get),"canceled/failed archive cannot publish partial/successful candidates");
        if(!reason.equals("pre-stop")&&!reason.equals("close-failure"))check(Hook.fired,"selected actual ZIP/stream boundary reached");
        check(prior.isFile()&&Arrays.equals(Files.readAllBytes(prior.toPath()),PLAIN),"earlier candidate bytes survive current archive cleanup");equal(Arrays.asList(Objects.requireNonNull(dir.list())),List.of("prior.plugin"),"all and only current archive generated files cleaned");
        if(reason.equals("pre-stop")){equal(Hook.count("zip-open"),0,"stop before central/zip work prevents actual ZipFile open");equal(charged(budget),0L,"no decompression charged");}
        if(reason.equals("zip-open")||reason.equals("enumerate")){equal(Hook.count("open:manifest.json"),0,"stop in ZIP work prevents manifest entry open");}
        if(reason.equals("manifest-open")){equal(Hook.readCount("manifest.json"),0,"stop before first manifest read prevents read");equal(charged(budget),0L,"no manifest bytes read");}
        if(reason.equals("manifest-read")){equal(Hook.readCount("manifest.json"),1,"stop on returned manifest chunk prevents additional reads");equal(charged(budget),(long)Hook.bytes("manifest.json"),"returned manifest chunk charged");}
        if(reason.startsWith("manifest-")||reason.equals("zip-open")||reason.equals("enumerate")){equal(JSONObject.parses,0,"canceled manifest never parsed");equal(Hook.count("open:plugins/alpha.plugin"),0,"no member extraction after manifest stop");}
        if(reason.equals("parse"))equal(Hook.count("open:plugins/alpha.plugin"),0,"stop during completed manifest parse prevents opening member");
        if(reason.equals("first-open")){equal(Hook.readCount("plugins/alpha.plugin"),0,"stop before member read");equal(Hook.lengths.get("plugins/alpha.plugin"),0L,"no bytes written to created member file");}
        if(reason.equals("first-read")){equal(Hook.readCount("plugins/alpha.plugin"),1,"stop after actual first chunk prevents additional reads");equal(Hook.lengths.get("plugins/alpha.plugin"),0L,"returned canceled member chunk not written");equal(charged(budget),(long)MANIFEST_BYTES.length+Hook.bytes("plugins/alpha.plugin"),"member chunk charged before cancellation");}
        if(reason.startsWith("first-"))equal(Hook.count("open:plugins/beta.py"),0,"no subsequent member opened");
        if(reason.equals("second-read")){equal(Hook.lengths.get("plugins/alpha.plugin"),(long)A.length,"first complete current archive member existed until rollback");equal(Hook.lengths.get("plugins/beta.py"),0L,"returned second stopped chunk not written");}
        if(reason.equals("zip-close")||reason.equals("close-failure")){equal(Hook.lengths.get("plugins/beta.py"),(long)B.length,"all normal members copied before close boundary");}
    }
    static OnboardingImportSession.Snapshot snapshot(){return OnboardingPluginImport.latest(context);}
    static void terminal(String id,OnboardingImportSession.State state,int imported,int failed)throws Exception{
        until(()->!snapshot().busy(),"actual job must retire only after cleanup and terminal journal");OnboardingImportSession.Snapshot s=snapshot();
        equal(s.id,id,"exact job");equal(s.state,state,"terminal state");equal(s.imported,imported,"known installation count");equal(s.skipped,0,"no invented duplicates");equal(s.failed,failed,"only genuinely invalid selected docs counted");equal(s.notAttempted,0,"user stop is not engine failure");
        equal(context.cache.list().length,0,"session and all remaining candidates released at terminal publication");equal(context.prefs.getInt("failed",-1),failed,"journal exact failure count");equal(context.prefs.getString("state",""),state.name(),"journal actual terminal state");
    }
    static String start(String... names){OnboardingImportSession.Snapshot result=OnboardingPluginImport.importResult(context,new Intent(names));check(result!=null,"admitted migration result");return result.id;}
    static void stageFault(File temp,String reason)throws Exception {
        File cache=new File(temp,"cache");check(cache.mkdir(),"synthetic app cache");context=new Context(cache);ContentResolver.ZIP=Files.readAllBytes(archive(temp).toPath());
        boolean failure=reason.equals("prior-failure"),prior=failure||reason.equals("prior-candidate")||reason.equals("prior-close");
        String[] documents=prior?(failure?new String[]{"unsupported.txt","earlier.plugin","ordinary.plugins.zip","later.py"}:new String[]{"earlier.plugin","ordinary.plugins.zip","later.py"}):new String[]{reason.equals("raw-read")?"ordinary.plugin":"ordinary.plugins.zip","later.py"};
        if(reason.equals("valid")){String id=start(documents);terminal(id,OnboardingImportSession.State.DONE,3,0);equal(PluginsController.ids,List.of("alpha","beta",""),"actual manifest expected ids and later raw candidate, sequential callback only");return;}
        if(reason.equals("close-failure")){Hook.failZipClose=true;String id=start(documents);terminal(id,OnboardingImportSession.State.DONE,1,1);equal(PluginsController.ids,List.of(""),"real archive close failure rejects current archive but continues later document");return;}
        Hook.match=switch(reason){case "metadata"->"metadata:ordinary.plugins.zip";case "provider-open"->"descriptor-open:ordinary.plugins.zip";case "stream-create"->"stream-create:ordinary.plugins.zip";case "provider-read"->"read:provider:ordinary.plugins.zip:1";case "raw-read"->"read:provider:ordinary.plugin:1";case "manifest-read"->"read:manifest.json:1";case "member-read","prior-candidate","prior-failure"->"read:plugins/beta.py:1";case "zip-close","prior-close"->"zip-close";default->throw new AssertionError(reason);};
        CountDownLatch blocked=new CountDownLatch(1),release=new CountDownLatch(1);Hook.action=()->{blocked.countDown();try{waitLatch(release,"test must release actual stopped IO");}catch(Exception e){throw new AssertionError(e);}};
        context.prefs.pauseStagedStop=prior;String id=start(documents);waitLatch(blocked,"actual provider/decompression/close barrier reached");
        OnboardingPluginImport.stopRemaining(context,id);equal(snapshot().state,OnboardingImportSession.State.STOPPING,"stop immediate but real read/close still admitted, worker owns cache");equal(PluginsController.ids,List.of(),"no installation while staging");equal(start("overlap.plugin"),id,"cannot admit another migration before actual worker retirement");
        release.countDown();
        if(prior){waitLatch(context.prefs.stagedStop,"stopped staging published before finish");File[] active=cache.listFiles();check(active!=null&&active.length==1&&active[0].isDirectory(),"same staging session retained");File[] files=active[0].listFiles();check(files!=null&&files.length==1,"current archive rollback leaves prior candidate only until global finish");check(Arrays.equals(Files.readAllBytes(files[0].toPath()),PLAIN),"prior candidate untouched before global cleanup");equal(snapshot().failed,failure?1:0,"only earlier genuinely rejected document recorded");context.prefs.releaseStaged.countDown();}
        terminal(id,OnboardingImportSession.State.CANCELED,0,failure?1:0);equal(PluginsController.ids,List.of(),"user canceled staging admits no installer");check(!ContentResolver.opened.contains("later.py")&&!ContentResolver.opened.contains("overlap.plugin"),"no later provider reads or overlapping batch");
        if(reason.equals("metadata")){equal(ContentResolver.opened,List.of(),"stop after metadata before provider open");}
        if(reason.equals("provider-open")){equal(Hook.count("stream-create:ordinary.plugins.zip"),0,"stop after actual descriptor open prevents stream creation");equal(Hook.count("descriptor-close:ordinary.plugins.zip"),1,"descriptor closed even though stream never opened");equal(Hook.readCount("provider:ordinary.plugins.zip"),0,"no provider bytes read");}
        if(reason.equals("stream-create")){equal(Hook.readCount("provider:ordinary.plugins.zip"),0,"stop after actual stream creation prevents read/write");equal(Hook.lengths.get("provider:ordinary.plugins.zip"),0L,"temp file remains empty");equal(Hook.count("close:provider:ordinary.plugins.zip"),1,"actual created stream closed by owner");equal(Hook.count("descriptor-close:ordinary.plugins.zip"),1,"actual descriptor closed by owner");}
        if(reason.equals("raw-read")){equal(Hook.readCount("provider:ordinary.plugin"),1,"raw source stop prevents following provider chunks");equal(Hook.lengths.get("provider:ordinary.plugin"),0L,"returned raw source chunk not written");}
        if(reason.equals("provider-read")){equal(Hook.readCount("provider:ordinary.plugins.zip"),1,"no further raw provider read");equal(Hook.lengths.get("provider:ordinary.plugins.zip"),0L,"canceled returned raw chunk not written");equal(Hook.count("zip-open"),0,"no decompression after provider copy cancellation");}
        if(reason.equals("manifest-read")){equal(Hook.readCount("manifest.json"),1,"stage canceled manifest stops after returned chunk");equal(JSONObject.parses,0,"stage canceled manifest never parses");}
        if(reason.equals("member-read")||prior&&!reason.equals("prior-close")){equal(Hook.readCount("plugins/beta.py"),1,"stage canceled local decompression stops after actual returned chunk");equal(Hook.lengths.get("plugins/beta.py"),0L,"stage canceled returned member chunk not written");}
        equal(FileLog.invalidDocuments,failure?1:0,"canceled document does not log/claim invalid result");
        // A new ordinary direct migration succeeds after actual old worker release.
        String next=start("fresh.plugin");check(!next.equals(id),"fresh job after stopped cache cleanup");terminal(next,OnboardingImportSession.State.DONE,1,0);equal(PluginsController.ids,List.of(""),"fresh candidate callback only");
    }
    static void admissionFault(File temp,String reason)throws Exception{
        File cache=new File(temp,"cache");check(cache.mkdir(),"isolated setup cache");context=new Context(cache);
        boolean tooMany=reason.startsWith("too-many"),stop=reason.endsWith("stop"),failPersist=reason.startsWith("persist-fail");
        String[] documents=new String[tooMany?33:2];for(int i=0;i<documents.length;i++)documents[i]="ordinary_"+i+".plugin";
        context.prefs.pauseInitial=true;context.prefs.failInitial=failPersist;
        String id=start(documents);waitLatch(context.prefs.initialStarted,"actual initial journal write reached before staging");
        check(snapshot().busy(),"exact worker retains ownership before staging journal completes");
        if(stop){OnboardingPluginImport.stopRemaining(context,id);equal(snapshot().state,OnboardingImportSession.State.STOPPING,"stop wins while initial journal in flight");equal(start("overlap.plugin"),id,"initial in-flight worker still owns admission");}
        context.prefs.releaseInitial.countDown();
        if(stop){terminal(id,OnboardingImportSession.State.CANCELED,0,0);equal(ContentResolver.opened,List.of(),"no unseen provider work after stop in initial journal");equal(PluginsController.ids,List.of(),"no unseen candidate outcome");}
        else if(tooMany||failPersist){terminal(id,OnboardingImportSession.State.DONE,0,documents.length);equal(ContentResolver.opened,List.of(),"old known admission failure does not read providers");equal(PluginsController.ids,List.of(),"old failure count preserved, no candidate admitted");}
        else{terminal(id,OnboardingImportSession.State.DONE,documents.length,0);equal(PluginsController.ids,List.of("",""),"normal successful initial journal admits all direct candidates");}
    }
    public static void main(String[] args)throws Exception{try{String[] a=args[0].split(":");File temp=new File(args[1]);switch(a[0]){case "copy":copyFault(a[1]);break;case "archive":archiveFault(temp,a[1]);break;case "stage":stageFault(temp,a[1]);break;case "admission":admissionFault(temp,a[1]);break;default:throw new AssertionError(args[0]);}}catch(Throwable t){t.printStackTrace();System.exit(1);}}
}

/** Deterministic observer around actual JDK reads. It changes no ZIP bytes. */
class Hook {
    static String match="";static Runnable action;static volatile boolean fired,failZipClose;
    static final Map<String,Integer> counts=new ConcurrentHashMap<>(),readCounts=new ConcurrentHashMap<>(),bytes=new ConcurrentHashMap<>();
    static final Map<String,Long> lengths=new ConcurrentHashMap<>();
    static void event(String e){counts.merge(e,1,Integer::sum);if(!fired&&e.equals(match)){fired=true;action.run();}}
    static int count(String e){return counts.getOrDefault(e,0);}static int readCount(String n){return readCounts.getOrDefault(n,0);}static int bytes(String n){return bytes.getOrDefault(n,0);}
    static File session(){if(OnboardingCopyCancellationFixture.sessionPath!=null)return OnboardingCopyCancellationFixture.sessionPath;File[] f=OnboardingCopyCancellationFixture.context.cache.listFiles();return f==null||f.length!=1?null:f[0];}
    static void recordFileLength(String name){
        File dir=session();if(dir==null)return;File[] files=dir.listFiles();if(files==null)return;
        String ext=name.startsWith("provider:")?name.substring(name.lastIndexOf('.')+1):name.endsWith(".py")?"py":"plugin";
        // Match only the newly generated ordinary document/member file. All
        // test archive member suffixes differ, and prior raw candidate has
        // document prefix rather than plugin prefix.
        String prefix=name.startsWith("provider:")?"document-":"plugin-";
        for(File f:files)if(f.getName().startsWith(prefix)&&f.getName().endsWith("."+ext))lengths.put(name,f.length());
    }
}
class FixtureReadStream extends FilterInputStream{
    final String name;final Thread worker=Thread.currentThread();FixtureReadStream(InputStream in,String name){super(in);this.name=name;}
    @Override public int read(byte[] b,int off,int len)throws IOException{
        int n=in.read(b,off,len);int index=Hook.readCounts.merge(name,1,Integer::sum);if(n>0){Hook.bytes.merge(name,n,Integer::sum);Hook.event("read:"+name+":"+index);}else if(n==-1)Hook.event("eof:"+name);return n;
    }
    @Override public void close()throws IOException{
        super.close();if(Thread.currentThread()==worker){Hook.recordFileLength(name);Hook.event("close:"+name);}
    }
}
class FixtureZipFile extends ZipFile{
    FixtureZipFile(File f)throws IOException{super(f);Hook.event("zip-open");}
    @Override public Enumeration<? extends ZipEntry> entries(){Enumeration<? extends ZipEntry> real=super.entries();return new Enumeration<ZipEntry>(){int count;public boolean hasMoreElements(){return real.hasMoreElements();}public ZipEntry nextElement(){ZipEntry entry=real.nextElement();Hook.event("enumerate:"+(++count));return entry;}};}
    @Override public InputStream getInputStream(ZipEntry entry)throws IOException{InputStream real=super.getInputStream(entry);Hook.event("open:"+entry.getName());return new FixtureReadStream(real,entry.getName());}
    @Override public void close()throws IOException{super.close();Hook.event("zip-close");if(Hook.failZipClose)throw new IOException("synthetic ordinary ZIP close failure");}
}

class PluginsController{
    interface InstallCallback{void onResult(boolean ok,String error,Object plugin);}
    static final String MIGRATION_ALREADY_PRESENT="already present",MIGRATION_ENGINE_UNAVAILABLE="Python engine failed to start";
    static final List<String> ids=new CopyOnWriteArrayList<>();static PluginsController getInstance(){return new PluginsController();}
    void installPluginForMigration(File source,String expectedId,InstallCallback done){try{OnboardingCopyCancellationFixture.check(source.isFile(),"live inert candidate");byte[] content=Files.readAllBytes(source.toPath());byte[] expected="alpha".equals(expectedId)?OnboardingCopyCancellationFixture.A:"beta".equals(expectedId)?OnboardingCopyCancellationFixture.B:OnboardingCopyCancellationFixture.PLAIN;OnboardingCopyCancellationFixture.check(Arrays.equals(content,expected),"installer receives exact inert bytes only");ids.add(expectedId==null?"":expectedId);done.onResult(true,null,null);}catch(Exception e){throw new AssertionError(e);}}
}
class PluginSinkGate{static boolean refuseFromPlugin(String action,boolean fallback){return false;}}
class Context{static final int MODE_PRIVATE=0;final File cache;final SharedPreferences prefs=new SharedPreferences();final ContentResolver resolver=new ContentResolver();Context(File cache){this.cache=cache;}SharedPreferences getSharedPreferences(String name,int mode){return prefs;}Context getApplicationContext(){return this;}File getCacheDir(){return cache;}ContentResolver getContentResolver(){return resolver;}}
class SharedPreferences{
    final Map<String,Object> values=new ConcurrentHashMap<>();volatile boolean pauseStagedStop,pauseInitial,failInitial;final CountDownLatch stagedStop=new CountDownLatch(1),releaseStaged=new CountDownLatch(1),initialStarted=new CountDownLatch(1),releaseInitial=new CountDownLatch(1);
    String getString(String k,String d){return (String)values.getOrDefault(k,d);}int getInt(String k,int d){return (Integer)values.getOrDefault(k,d);}Editor edit(){return new Editor();}
    class Editor{final Map<String,Object> changes=new HashMap<>();Editor putString(String k,String v){changes.put(k,v);return this;}Editor putInt(String k,int v){changes.put(k,v);return this;}boolean commit(){if(pauseInitial&&"COPYING".equals(changes.get("state"))){pauseInitial=false;initialStarted.countDown();try{OnboardingCopyCancellationFixture.waitLatch(releaseInitial,"release actual initial journal barrier");}catch(Exception e){throw new AssertionError(e);}if(failInitial)return false;}values.putAll(changes);if(pauseStagedStop&&"STOPPING".equals(changes.get("state"))){pauseStagedStop=false;stagedStop.countDown();try{OnboardingCopyCancellationFixture.waitLatch(releaseStaged,"release journal barrier");}catch(Exception e){throw new AssertionError(e);}}return true;}}
}
class Intent{static final String ACTION_OPEN_DOCUMENT="action",CATEGORY_OPENABLE="open",EXTRA_ALLOW_MULTIPLE="multiple";static final int FLAG_GRANT_READ_URI_PERMISSION=1;final ClipData data;Intent(String... n){data=new ClipData(n);}Intent addCategory(String v){return this;}Intent setType(String v){return this;}Intent putExtra(String k,boolean v){return this;}Intent addFlags(int f){return this;}Uri getData(){return null;}ClipData getClipData(){return data;}}
class ClipData{final String[] names;ClipData(String[] n){names=n;}int getItemCount(){return names.length;}Item getItemAt(int i){return new Item(names[i]);}static class Item{final String name;Item(String n){name=n;}Uri getUri(){return new Uri(name);}}}
class Uri{final String name;Uri(String n){name=n;}String getScheme(){return "content";}String getLastPathSegment(){return name;}}
class ContentResolver{static byte[] ZIP;static final List<String> opened=new CopyOnWriteArrayList<>();Cursor query(Uri u,String[] a,String b,String[] c,String d,CancellationSignal s){Hook.event("metadata:"+u.name);return null;}AssetFileDescriptor openAssetFileDescriptor(Uri u,String m,CancellationSignal s){opened.add(u.name);AssetFileDescriptor descriptor=new AssetFileDescriptor(u.name);Hook.event("descriptor-open:"+u.name);return descriptor;}}
class AssetFileDescriptor implements AutoCloseable{final String name;AssetFileDescriptor(String n){name=n;}InputStream createInputStream(){InputStream stream=new FixtureReadStream(new ByteArrayInputStream(name.endsWith(".plugins.zip")?ContentResolver.ZIP:OnboardingCopyCancellationFixture.PLAIN),"provider:"+name);Hook.event("stream-create:"+name);return stream;}public void close(){Hook.event("descriptor-close:"+name);}}
class Cursor implements AutoCloseable{boolean moveToFirst(){return false;}int getColumnIndex(String n){return -1;}String getString(int n){return null;}public void close(){}}
class OpenableColumns{static final String DISPLAY_NAME="display";}
class CancellationSignal{volatile boolean canceled;void cancel(){canceled=true;}}
class FileLog{static int invalidDocuments;static void e(Throwable t){}static void e(String m,Throwable t){if(m.contains("skipped invalid document"))invalidDocuments++;}}
// Only the known valid synthetic manifest is decoded at this seam. Exact
// received bytes are verified before returning fixture metadata, never code.
class JSONObject{
    static int parses;final String id;JSONObject(String manifest){OnboardingCopyCancellationFixture.equal(manifest,OnboardingCopyCancellationFixture.MANIFEST,"real copied manifest bytes before known JSON seam");parses++;Hook.event("parse");id=null;}JSONObject(String id,boolean entry){this.id=id;}
    JSONArray optJSONArray(String k){return k.equals("plugins")?new JSONArray():null;}int optInt(String k,int d){return k.equals("version")?1:d;}
    String optString(String k){if(id==null)return k.equals("format")?"exteraless-plugins":"";return k.equals("id")?id:k.equals("file")?"plugins/"+id+(id.equals("alpha")?".plugin":".py"):"";}
}
class JSONArray{int length(){return 2;}JSONObject getJSONObject(int n){return new JSONObject(n==0?"alpha":"beta",true);}}
