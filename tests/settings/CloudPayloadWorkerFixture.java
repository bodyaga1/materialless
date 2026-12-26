package tw.nekomimi.nekogram.helpers;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.BiConsumer;
public class CloudPayloadWorkerFixture {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 static void await(CountDownLatch c)throws Exception{check(c.await(5,TimeUnit.SECONDS),"latch timeout");}
 static void reject(Runnable r){boolean rejected=false;try{r.run();}catch(RejectedExecutionException expected){rejected=true;}check(rejected,"expected saturation rejection");}
 static void boundedCancellation()throws Exception{
   CloudPayloadWorker w=new CloudPayloadWorker();
   CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1),newDone=new CountDownLatch(1);
   AtomicBoolean interrupted=new AtomicBoolean(),runningCallback=new AtomicBoolean(),queuedRan=new AtomicBoolean(),queuedCallback=new AtomicBoolean();
   AtomicReference<String> result=new AtomicReference<>(),thread=new AtomicReference<>();
   Runnable running=w.submit(()->{entered.countDown();try{release.await();}catch(InterruptedException e){interrupted.set(true);}return "stale";},(v,e)->runningCallback.set(true));
   await(entered);
   Runnable queued=w.submit(()->{queuedRan.set(true);return "queued";},(v,e)->queuedCallback.set(true));
   reject(()->w.submit(()->"overflow",(v,e)->{}));
   queued.run();queued.run();
   for(int i=0;i<500;i++){
      Runnable discarded=w.submit(()->{queuedRan.set(true);return "stale queue";},(v,e)->queuedCallback.set(true));
      discarded.run(); discarded.run();
   }
   w.submit(()->"current",(v,e)->{result.set(v);thread.set(Thread.currentThread().getName());newDone.countDown();});
   running.run();running.run();
   reject(()->w.submit(()->"still over capacity",(v,e)->{}));
   release.countDown();await(newDone);
   check("current".equals(result.get()),"replacement lost");check("cloud-payload".equals(thread.get()),"not worker thread");
   check(!interrupted.get()&&!runningCallback.get()&&!queuedRan.get()&&!queuedCallback.get(),"canceled work ran/callback/interrupted");
 }
 static void immediateFollowup()throws Exception{
   CloudPayloadWorker w=new CloudPayloadWorker(); CountDownLatch done=new CountDownLatch(1);
   AtomicReference<String> diagnostic=new AtomicReference<>();
   w.submit(()->"first",(value,error)->{
      try {
        check("first".equals(value)&&error==null,"first failed");
        // This is invoked while the sole worker is still executing FutureTask.done.
        w.submit(()->"second",(v,e)->{if(!"second".equals(v)||e!=null)diagnostic.set("bad second");done.countDown();});
      }catch(Throwable t){diagnostic.set(t.toString());done.countDown();}
   });
   await(done);check(diagnostic.get()==null,"immediate follow-up "+diagnostic.get());
 }
 static void independentPools()throws Exception{
   CloudPayloadWorker cloud=new CloudPayloadWorker();
   CloudPayloadWorker local=new CloudPayloadWorker("local-settings-read");
   CountDownLatch cloudEntered=new CountDownLatch(1),cloudRelease=new CountDownLatch(1),cloudDone=new CountDownLatch(1),localDone=new CountDownLatch(1);
   AtomicReference<String> cloudThread=new AtomicReference<>(),localThread=new AtomicReference<>();
   cloud.submit(()->{cloudEntered.countDown();cloudRelease.await();return 1;},(v,e)->{});
   await(cloudEntered);
   cloud.submit(()->2,(v,e)->{cloudThread.set(Thread.currentThread().getName());cloudDone.countDown();});
   reject(()->cloud.submit(()->3,(v,e)->{}));
   local.submit(()->4,(v,e)->{localThread.set(Thread.currentThread().getName());localDone.countDown();});
   await(localDone);
   check("local-settings-read".equals(localThread.get())&&cloudDone.getCount()==1,"local read must not queue behind a saturated cloud pool");
   cloudRelease.countDown();await(cloudDone);
   check("cloud-payload".equals(cloudThread.get()),"default cloud worker name changed");

   CountDownLatch localEntered=new CountDownLatch(1),localRelease=new CountDownLatch(1),localQueuedDone=new CountDownLatch(1),nextCloudDone=new CountDownLatch(1);
   local.submit(()->{localEntered.countDown();localRelease.await();return 5;},(v,e)->{});
   await(localEntered);
   local.submit(()->6,(v,e)->localQueuedDone.countDown());
   reject(()->local.submit(()->7,(v,e)->{}));
   cloud.submit(()->8,(v,e)->nextCloudDone.countDown());
   await(nextCloudDone);
   check(localQueuedDone.getCount()==1,"cloud work must not wait behind local reads");
   localRelease.countDown();await(localQueuedDone);
 }
 static void errors()throws Exception{
   CloudPayloadWorker w=new CloudPayloadWorker();
   for(Throwable expected:new Throwable[]{new java.io.IOException("checked"),new IllegalArgumentException("runtime"),new AssertionError("error")}) {
      CountDownLatch done=new CountDownLatch(1);AtomicReference<Throwable> actual=new AtomicReference<>();
      w.submit(()->{if(expected instanceof Exception)throw (Exception)expected;throw (Error)expected;},(v,e)->{actual.set(e);done.countDown();});
      await(done);check(actual.get()==expected,"cause not preserved");
   }
   CountDownLatch done=new CountDownLatch(1);AtomicInteger seen=new AtomicInteger();Runnable cancel=w.submit(()->42,(v,e)->{if(v==42&&e==null)seen.incrementAndGet();done.countDown();});
   await(done);cancel.run();check(seen.get()==1,"completed work callback changed");
 }
 public static void main(String[] args)throws Exception{boundedCancellation();immediateFollowup();independentPools();errors();System.out.println("PASS exact worker: queued removal 500 cycles, saturation, running no-interrupt + no stale callback, immediate followup, independent named pools, all exception classes, complete/cancel idempotence");}
}
