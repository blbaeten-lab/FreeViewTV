package com.freeview.tv;

import android.app.Instrumentation;
import android.content.res.Configuration;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.function.BooleanSupplier;

/** Evidence-only native Android instrumentation. No provider, playlist import,
 * real account, raw media upload or production change. The runner generates
 * every segment from the exact existing video-only synthetic fixture. */
@RunWith(AndroidJUnit4.class)
public final class LiveSegmentRecovery4367Instrumentation {
 private static final String REASON="Live media segment unavailable • refreshing same channel";
 private final Instrumentation instrumentation=InstrumentationRegistry.getInstrumentation();
 private MainActivity activity;
 private MainActivity.Channel selected;
 private ExoPlayer engine;
 private final AtomicInteger errors=new AtomicInteger(), frames=new AtomicInteger();
 private final AtomicInteger failureStatus=new AtomicInteger();
 private final AtomicReference<String> failureUri=new AtomicReference<>("");
 private final AtomicBoolean queuedByApp=new AtomicBoolean();
 private static void mark(String text){Log.i("EliteProof",text);}
 private volatile boolean mainUnresponsive;
 private void dumpRelevantThreads(String why){
  mark("Diagnostic thread snapshot: "+why);
  try{
   for(Map.Entry<Thread,StackTraceElement[]> e:Thread.getAllStackTraces().entrySet()){
    String name=e.getKey().getName();
    if(!(name.equals("main")||name.contains("ExoPlayer")||name.contains("Loader")||name.contains("Instr")||name.contains("Elite-local")||name.contains("ScenarioClose")))continue;
    mark("Thread "+name+" state="+e.getKey().getState());
    StackTraceElement[] frames=e.getValue();
    for(int n=0;n<Math.min(32,frames.length);n++)mark("  at "+frames[n]);
   }
  }catch(Throwable e){mark("Thread snapshot unavailable: "+e.getClass().getSimpleName());}
 }
 private void ui(Runnable r){
  java.util.concurrent.CountDownLatch finished=new java.util.concurrent.CountDownLatch(1);
  AtomicReference<Throwable> failed=new AtomicReference<>();
  new android.os.Handler(android.os.Looper.getMainLooper()).post(()->{
   try{r.run();}catch(Throwable e){failed.set(e);}finally{finished.countDown();}
  });
  try{
   if(!finished.await(5,java.util.concurrent.TimeUnit.SECONDS)){
    mainUnresponsive=true;dumpRelevantThreads("MainLooper did not complete the test's posted UI task within 5s");
    throw new AssertionError("MainLooper did not complete posted UI diagnostic task");
   }
  }catch(InterruptedException e){Thread.currentThread().interrupt();throw new AssertionError(e);}
  Throwable error=failed.get();if(error instanceof Error)throw (Error)error;
  if(error!=null)throw new AssertionError(error);
 }

 private boolean query(BooleanSupplier fn){
  AtomicBoolean result=new AtomicBoolean();ui(()->result.set(fn.getAsBoolean()));return result.get();
 }
 private void waitFor(String phase,long millis,BooleanSupplier done){
  mark("Await: "+phase+" (max "+millis+" ms)");
  long deadline=SystemClock.elapsedRealtime()+millis;
  while(SystemClock.elapsedRealtime()<deadline){
   if(done.getAsBoolean()){mark(phase+" confirmed");return;}
   SystemClock.sleep(100);
  }
  mark("Timed out waiting for "+phase+"; atomic errors="+errors.get()+", first frames="+frames.get());
  String detail="not initialized";
  if(activity!=null){AtomicReference<String> status=new AtomicReference<>();ui(()->{
   status.set("player="+(engine!=null?engine.getPlaybackState():-1)+", playing="+(engine!=null&&engine.isPlaying())+
     ", frames="+frames.get()+", errors="+errors.get()+", status="+activity.status.getText()+
     ", pending="+activity.recoveryPending117+", recovery="+activity.lastInterruption111);
  });detail=status.get();}
  fail("Timed out: "+phase+"; "+detail);
 }
 private long position(){AtomicLong p=new AtomicLong();ui(()->p.set(engine.getCurrentPosition()));return p.get();}
 private long rendered(){AtomicLong n=new AtomicLong();ui(()->n.set(activity.rendered3689(engine)));return n.get();}
 private boolean healthy(){return query(()->activity.player==engine&&activity.view.getPlayer()==engine&&
    activity.current==selected&&engine.isPlaying()&&engine.getPlayerError()==null&&!activity.recoveryPending117);}
 private void assertSameActive(){
  ui(()->{
   assertSame("Actual app retained channel object",selected,activity.current);
   assertSame("Actual app retained original player",engine,activity.player);
   assertSame("Actual view retained original player",engine,activity.view.getPlayer());
   assertFalse("Live recovery is not movie playback",activity.media(selected));
   assertNotNull(engine.getCurrentMediaItem());
   assertNotNull(engine.getCurrentMediaItem().localConfiguration);
   assertEquals(selected.url,engine.getCurrentMediaItem().localConfiguration.uri.toString());
  });
 }
 @Test public void actualStartedLiveHlsSegment404ReloadsOnlySameStream() throws Exception{
  try(LocalHls hls=new LocalHls(instrumentation.getContext().getAssets())){
   ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class);
   boolean succeeded=false;
   try{
   scenario.onActivity(a->activity=a);
   ui(()->{
    Configuration tv=new Configuration(activity.getResources().getConfiguration());
    tv.uiMode=(tv.uiMode&~Configuration.UI_MODE_TYPE_MASK)|Configuration.UI_MODE_TYPE_TELEVISION;
    activity.getResources().updateConfiguration(tv,activity.getResources().getDisplayMetrics());
    assertTrue("Actual TV-resource path",activity.television());
    activity.stopPlayback3328(false);
    activity.foreground110=true;activity.homeOpen=false;activity.section="TV Guide";
    activity.category="TV Guide";activity.query="";
    activity.firstLivePending3377=false;activity.firstLiveReady3377=false;
    activity.home.setVisibility(View.GONE);activity.workspace.setVisibility(View.VISIBLE);
    activity.side.setVisibility(View.VISIBLE);activity.navBar.setVisibility(View.VISIBLE);
    if(activity.settingsPage!=null)activity.settingsPage.setVisibility(View.GONE);
    activity.getPreferences(0).edit().putInt("liveMode293",0).putInt("preview122",0)
     .putInt("bufferMode3295_live",0).putBoolean("autoBuffer505",false)
     .putBoolean("extendedRecovery112",false).putBoolean("nativeLiveDefault4241",false)
     .putBoolean("nativeEmbedded4245",false).apply();
    activity.dbRows74.clear();activity.visible.clear();activity.guideEntries101=new HashMap<>();
    selected=new MainActivity.Channel("Synthetic HLS Recovery",hls.url(),"Synthetic Test");
    selected.kind128="live";selected.id="hls-proof";selected.provider="Local validation";
    MainActivity.Channel distractor=new MainActivity.Channel("Do not switch",hls.distractorURL(),"Synthetic Test");
    distractor.kind128="live";distractor.id="never-switch";distractor.provider="Local validation";
    activity.dbRows74.add(selected);activity.dbRows74.add(distractor);
    long t=System.currentTimeMillis();
    for(MainActivity.Channel c:activity.dbRows74){
     ArrayList<MainActivity.GuideEntry101> list=new ArrayList<>();
     MainActivity.GuideEntry101 e=new MainActivity.GuideEntry101(t-900000,t+900000,"Synthetic programme");
     e.description="Local procedural validation only";list.add(e);activity.guideEntries101.put(c.id,list);
    }
    activity.renderNow74(false);activity.applyPreview122();
    // Use exactly the production guide-selection entry point, which constructs
    // its own player, data source and LiveSegmentRetryR192 listener.
    activity.watchGuideChannel4064(selected);
    assertSame(selected,activity.current);engine=activity.player;
    assertNotNull("Production entry point created the player",engine);
    engine.addListener(new Player.Listener(){
     @Override public void onRenderedFirstFrame(){frames.incrementAndGet();}
     @Override public void onPlayerError(PlaybackException error){
      errors.incrementAndGet();failureStatus.set(activity.httpStatus3620(error));
      failureUri.set(activity.failedLiveRequestR192(error));
      if(activity.recoveryPending117&&REASON.equals(activity.lastInterruption111))queuedByApp.set(true);
      mark("Test listener saw real player error: status="+failureStatus.get()+", same segment URI="+hls.segmentURL(10).equals(failureUri.get())+", app pending="+activity.recoveryPending117+", reason="+activity.lastInterruption111);
     }
    });
   });
    waitFor("First rendered frame and actual started HLS",20000,()->healthy()&&frames.get()>0&&rendered()>0);
    long firstPosition=position();
    waitFor("Pre-fault playback timeline advances",4000,()->healthy()&&position()-firstPosition>=500);
    assertSameActive();assertEquals("No pre-playback fault",0,hls.faults.get());
    assertEquals("No pre-playback player error",0,errors.get());
    assertTrue("Initial manifest served",hls.playlists.get()>0);
    assertTrue("Initial successful media served",hls.segments.get()>0);
    long positionBeforeFault=position(), renderedBeforeFault=rendered();
    mark("Publishing one new live media segment with a one-shot HTTP 404; position="+positionBeforeFault+", rendered="+renderedBeforeFault);
    hls.exposeFault();
    // A transient HTTP segment 404 can recover inside Media3's loader before a
    // fatal Player.Listener callback. The previous diagnostic demonstrated that
    // exact case. Don't force the app-level fallback or require a needless reload.
    waitFor("Actual single HLS segment HTTP404 response delivered",20000,()->hls.faultDelivered.get()==1);
    assertEquals("Exactly one real HTTP fault",1,hls.faults.get());
    waitFor("Healthy same-channel stream after successful post-fault media delivery",25000,
      ()->healthy()&&hls.manifestsAfterFault.get()>0&&hls.mediaAfterFault.get()>0&&
           (hls.faultSegmentRecovered.get()>0||queuedByApp.get()));
    assertSameActive();
    // The manifest is never slid: its media sequence stays 0. The fault is
    // segment10, starting at 20s and ending at 22s. Verify actual playback
    // traverses beyond that recovered content rather than just remaining READY
    // while idling on pre-fault buffered content.
    waitFor("Native playback timeline crosses recovered segment end at 22000ms",20000,
      ()->healthy()&&position()>=22000);
    assertSameActive();
    long resumedPosition=position(), resumedRendered=rendered();
    assertTrue("Recovered output decoder counter available",resumedRendered>=0);
    mark("Post-fault decoded playback past segment10: position="+resumedPosition+", rendered="+resumedRendered);
    waitFor("Post-fault position and actual rendered video output both advance",5000,
      ()->healthy()&&position()-resumedPosition>=500&&rendered()>resumedRendered);
    assertSameActive();
    long finalPosition=position(), finalRendered=rendered();
    assertEquals("No additional HTTP fault",1,hls.faults.get());
    assertEquals("No other channel requested",0,hls.distractorRequests.get());
    assertNull("No loopback server error",hls.serverFailure.get());
    int fatalErrors=errors.get();
    ui(()->{
     String continuity=activity.liveContinuity3687.report();
     if(fatalErrors==0){
      assertTrue("Original failed segment successfully delivered on same loader",hls.faultSegmentRecovered.get()>0);
      assertFalse("No unnecessary app reload",queuedByApp.get());
      assertTrue("No forced app reload: "+continuity,continuity.contains("reload attempts 0;"));
      assertFalse("No app recovery reason claimed",REASON.equals(activity.getPreferences(0).getString("lastRecovery119","")));
     }else{
      assertEquals("At most one fatal player error",1,fatalErrors);
      assertEquals(404,failureStatus.get());
      assertEquals(hls.segmentURL(10),failureUri.get());
      assertTrue("Production app queued its segment-specific recovery",queuedByApp.get());
      assertEquals("Specific app recovery reason",REASON,activity.getPreferences(0).getString("lastRecovery119",""));
      assertTrue("One and only one actual app reload: "+continuity,continuity.contains("reload attempts 1;"));
     }
     assertFalse("No terminal unavailable status",activity.status.getText().toString().contains("Stream unavailable"));
    });
    String route=fatalErrors==0?"Media3 internal segment retry; no app fatal fallback needed":"Application same-channel segment reload";
    mark("PASS: actual started HLS survived deliberate segment HTTP404; route="+route+
      "; initial position="+positionBeforeFault+", recovered position="+resumedPosition+", final position="+finalPosition+
      "; recovered rendered="+resumedRendered+", final rendered="+finalRendered+
      "; same player/channel, fault recovered segment count="+hls.faultSegmentRecovered.get()+", no alternate request.");
    succeeded=true;
   }catch(Exception|AssertionError e){
    mark("Test result exception: "+e);dumpRelevantThreads("test failed");throw e;
   }finally{
    if(!mainUnresponsive){
     try{
      mark("Stopping playback and finishing the disposable app via bounded real main-thread action");
      ui(()->{activity.stopPlayback3328(false);assertNull("Player released",activity.player);activity.finish();});
      waitFor("Activity finish requested after player release",5000,()->query(()->activity.isFinishing()||activity.isDestroyed()));
      mark("Playback cleanup and Activity finish complete; no ActivityScenario waitForIdleSync");
     }catch(Throwable e){mark("Playback cleanup failure: "+e);if(succeeded)throw new AssertionError(e);}
    }else mark("Skipping blocking playback cleanup after main-thread timeout; emulator disposable only");
   }
  }
 }

 private static final class LocalHls implements AutoCloseable {
  final AtomicInteger faults=new AtomicInteger(),faultDelivered=new AtomicInteger(),faultSegmentRecovered=new AtomicInteger(),playlists=new AtomicInteger(),segments=new AtomicInteger(),
    manifestsAfterFault=new AtomicInteger(),mediaAfterFault=new AtomicInteger(),distractorRequests=new AtomicInteger();
  final AtomicReference<String> serverFailure=new AtomicReference<>();
  private final AtomicInteger phase=new AtomicInteger();
  private final ServerSocket listener;
  private final java.util.concurrent.ExecutorService workers=java.util.concurrent.Executors.newFixedThreadPool(3);
  private final Thread acceptThread;
  private final byte[][] video=new byte[20][];
  private volatile boolean closed;
  LocalHls(android.content.res.AssetManager assets)throws IOException{
   for(int i=0;i<video.length;i++){
    try(InputStream input=assets.open(String.format(Locale.ROOT,"local-hls/segment-%02d.ts",i))){
     ByteArrayOutputStream output=new ByteArrayOutputStream();byte[] b=new byte[4096];int count;
     while((count=input.read(b))!=-1)output.write(b,0,count);
     video[i]=output.toByteArray();
     if(video[i].length<188||video[i][0]!=0x47)throw new IOException("Bad generated TS file "+i);
    }
   }
   listener=new ServerSocket(0,8,InetAddress.getByName("127.0.0.1"));
   acceptThread=new Thread(()->{
    while(!closed)try{
     Socket socket=listener.accept();workers.execute(()->serve(socket));
    }catch(IOException e){if(!closed)serverFailure.compareAndSet(null,e.toString());break;}
   },"Elite-local-HLS");acceptThread.setDaemon(true);acceptThread.start();
  }
  String url(){return "http://127.0.0.1:"+listener.getLocalPort()+"/live.m3u8";}
  String distractorURL(){return "http://127.0.0.1:"+listener.getLocalPort()+"/distractor.m3u8";}
  String segmentURL(int n){return "http://127.0.0.1:"+listener.getLocalPort()+String.format(Locale.ROOT,"/segment-%02d.ts",n);}
  void exposeFault(){if(!phase.compareAndSet(0,1))throw new AssertionError("Fault already enabled");}
  private byte[] playlist(int p){
   int n=p==0?10:p==1?11:20;
   StringBuilder b=new StringBuilder("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:0\n");
   for(int k=0;k<n;k++)b.append("#EXTINF:2.000000,\n").append(String.format(Locale.ROOT,"segment-%02d.ts\n",k));
   return b.toString().getBytes(StandardCharsets.US_ASCII);
  }
  private void serve(Socket socket){
   try(Socket s=socket){
    s.setSoTimeout(8000);
    BufferedReader in=new BufferedReader(new InputStreamReader(s.getInputStream(),StandardCharsets.US_ASCII));
    String line=in.readLine();if(line==null)return;
    String[] parts=line.split(" ",3);if(parts.length<2)return;
    boolean head=parts[0].equals("HEAD"), get=parts[0].equals("GET");
    if(!head&&!get){reply(s,405,"text/plain",new byte[0],0,false);return;}
    String range=null;while((line=in.readLine())!=null&&!line.isEmpty())if(line.regionMatches(true,0,"Range:",0,6))range=line.substring(6).trim();
    String path=parts[1];int question=path.indexOf('?');if(question>=0)path=path.substring(0,question);
    if(path.equals("/distractor.m3u8")){distractorRequests.incrementAndGet();reply(s,404,"text/plain",new byte[0],0,head);return;}
    if(path.equals("/live.m3u8")){
     int p=phase.get();playlists.incrementAndGet();if(p==2&&manifestsAfterFault.incrementAndGet()==1)mark("Loopback served first refreshed manifest after HTTP404");
     reply(s,200,"application/vnd.apple.mpegurl",playlist(p),0,head);return;
    }
    if(path.matches("/segment-[0-9]{2}\\.ts")){
     int idx=Integer.parseInt(path.substring(9,11));
     if(idx<0||idx>=video.length){reply(s,404,"text/plain",new byte[0],0,head);return;}
     if(idx==10&&get&&phase.compareAndSet(1,2)){
      faults.incrementAndGet();mark("Local server deliberately returns one HTTP404 for segment-10.ts");
      reply(s,404,"text/plain","One-shot synthetic outage".getBytes(StandardCharsets.US_ASCII),0,false);faultDelivered.incrementAndGet();mark("HTTP404 reply flushed");return;
     }
     int p=phase.get();
     if(idx>=(p==0?10:p==1?11:20)){reply(s,404,"text/plain",new byte[0],0,head);return;}
     int offset=0;if(range!=null&&range.matches("bytes=[0-9]+-")){
      long parsed=Long.parseLong(range.substring(6,range.length()-1));if(parsed>=video[idx].length){reply(s,416,"text/plain",new byte[0],0,head);return;}offset=(int)parsed;
     }
     reply(s,offset==0?200:206,"video/mp2t",video[idx],offset,head);
     if(get){
      segments.incrementAndGet();
      if(p==2&&idx>=10){
       if(mediaAfterFault.incrementAndGet()==1)mark("Loopback delivered first successful post-fault segment "+idx);
       if(idx==10&&faultSegmentRecovered.incrementAndGet()==1)mark("Loopback delivered original failed segment10 successfully");
      }
     }
     return;
    }
    reply(s,404,"text/plain",new byte[0],0,head);
   }catch(SocketException|SocketTimeoutException e){/* Media3 may cancel a load during its real stop/prepare reload. */}
   catch(Exception e){if(!closed)serverFailure.compareAndSet(null,e.toString());}
  }
  private static void reply(Socket s,int code,String mime,byte[] b,int offset,boolean head)throws IOException{
   String status=code==200?"OK":code==206?"Partial Content":code==404?"Not Found":code==416?"Range Not Satisfiable":"Method Not Allowed";
   String h="HTTP/1.1 "+code+" "+status+"\r\nContent-Type: "+mime+"\r\nContent-Length: "+(b.length-offset)+
    "\r\nCache-Control: no-store\r\nConnection: close\r\n"+(code==206?"Content-Range: bytes "+offset+"-"+(b.length-1)+"/"+b.length+"\r\n":"")+"\r\n";
   OutputStream out=s.getOutputStream();out.write(h.getBytes(StandardCharsets.US_ASCII));if(!head)out.write(b,offset,b.length-offset);out.flush();
  }
  @Override public void close()throws IOException{closed=true;listener.close();workers.shutdownNow();}
 }
}
