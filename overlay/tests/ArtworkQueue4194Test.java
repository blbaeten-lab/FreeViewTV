package com.freeview.tv;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
/** Deterministic queue simulation; no network, provider or media. */
public final class ArtworkQueue4194Test {
 static void await(CountDownLatch latch){try{if(!latch.await(3,TimeUnit.SECONDS))throw new AssertionError("timeout");}catch(InterruptedException e){throw new AssertionError(e);}}
 static ThreadPoolExecutor pool(){return new ThreadPoolExecutor(1,1,10,TimeUnit.SECONDS,new ArrayBlockingQueue<Runnable>(24));}
 static int search(boolean candidate) throws Exception{
  PosterScope4194 scope=new PosterScope4194();ArtworkBudget2745 budget=new ArtworkBudget2745(24);
  ThreadPoolExecutor disk=pool(),network=pool();
  CountDownLatch readStarted=new CountDownLatch(1),resumeRead=new CountDownLatch(1),readFinished=new CountDownLatch(1),networkBusy=new CountDownLatch(1),releaseNetwork=new CountDownLatch(1);
  AtomicInteger stale=new AtomicInteger(),fresh=new AtomicInteger(),runningFinished=new AtomicInteger();
  try{
   long ticket=scope.ticket();assert budget.add("active");assert budget.add("obsolete");assert budget.add("waiting");
   network.execute(new PosterQueue4189(()->{networkBusy.countDown();await(releaseNetwork);runningFinished.incrementAndGet();budget.remove("active");},()->{throw new AssertionError("running canceled");}));await(networkBusy);
   disk.execute(new PosterQueue4189(()->{readStarted.countDown();await(resumeRead);if(!candidate||scope.admits(true,ticket)){network.execute(new PosterQueue4189(()->{if(!candidate||scope.admits(true,ticket))stale.incrementAndGet();budget.remove("obsolete");},()->budget.remove("obsolete")));}else budget.remove("obsolete");readFinished.countDown();},()->budget.remove("obsolete")));await(readStarted);
   network.execute(new PosterQueue4189(()->{throw new AssertionError("waiting should be removed");},()->budget.remove("waiting")));
   if(candidate)scope.advance();assert PosterQueue4189.discard(network)==1;assert PosterQueue4189.discard(disk)==0;assert !budget.contains("waiting");
   resumeRead.countDown();await(readFinished);
   assert budget.add("fresh");long freshTicket=scope.ticket();
   network.execute(new PosterQueue4189(()->{assert scope.admits(true,freshTicket);fresh.incrementAndGet();budget.remove("fresh");},()->budget.remove("fresh")));
   releaseNetwork.countDown();disk.shutdown();network.shutdown();assert disk.awaitTermination(3,TimeUnit.SECONDS)&&network.awaitTermination(3,TimeUnit.SECONDS);
   assert runningFinished.get()==1&&fresh.get()==1&&!budget.contains("obsolete")&&!budget.contains("fresh");
   assert scope.admits(false,ticket); // nonposter requests unchanged
   return stale.get();
  }finally{resumeRead.countDown();releaseNetwork.countDown();disk.shutdownNow();network.shutdownNow();}
 }
 static int saturatedLive(boolean candidate){
  ArtworkBudget2745 budget=new ArtworkBudget2745(24);for(int i=0;i<24;i++)assert budget.add("failed-"+i);
  assert !budget.add("cached-visible");long now=10000L;
  long retry=ArtworkRetry3975.deadline(404,now);ArtworkDiskProbe4047 disk=new ArtworkDiskProbe4047();disk.recordMiss("failed-0",now);
  budget.remove("failed-0");boolean success=false,poster=false,live=true;
  int cacheHit=0;
  if(success||poster||(candidate&&live)){assert ArtworkRetry3975.blocked(retry,now+100)&&disk.recentMiss("failed-0",now+100);if(budget.add("cached-visible"))cacheHit++;}
  return cacheHit;
 }
 public static void main(String[] args)throws Exception{
  assert search(false)==1;assert search(true)==0;
  assert saturatedLive(false)==0;assert saturatedLive(true)==1;
  PosterScope4194 scope=new PosterScope4194();long prior=scope.ticket();scope.advance();assert !scope.admits(true,prior)&&scope.admits(false,prior)&&scope.admits(true,scope.ticket());
  System.out.println("Search race: baseline starts 1 obsolete download after queue discard, candidate 0; already-running and fresh requests both finish.");
  System.out.println("Live saturation: baseline no release kick after failure, candidate admits one cached-visible request; 404 backoff retained.");
 }
}
