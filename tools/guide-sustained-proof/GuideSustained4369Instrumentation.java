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
public final class GuideSustained4369Instrumentation {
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
 private void key(int code){
  long now=SystemClock.uptimeMillis();
  assertTrue(instrumentation.getUiAutomation().injectInputEvent(new android.view.KeyEvent(now,now,android.view.KeyEvent.ACTION_DOWN,code,0),true));
  assertTrue(instrumentation.getUiAutomation().injectInputEvent(new android.view.KeyEvent(now,SystemClock.uptimeMillis(),android.view.KeyEvent.ACTION_UP,code,0),true));
 }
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
 @Test public void sustainedLiveFullscreenBackTwice() throws Exception{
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
    selected=new MainActivity.Channel("AAA Synthetic HLS Guide",hls.url(),"Synthetic Test");
    selected.kind128="live";selected.id="hls-proof";selected.provider="Local validation";
    MainActivity.Channel distractor=new MainActivity.Channel("ZZZ Do not switch",hls.distractorURL(),"Synthetic Test");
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
    // API-30 phone emulator starts touch-mode; establish the same D-pad navigation
    // state as Fire TV before full screen. No synthetic selection mutation.
    ui(()->{assertTrue(activity.list.requestFocus());mark("Before D-pad: touch="+activity.list.isInTouchMode()+", selection="+activity.list.getSelectedItemPosition());});
    key(android.view.KeyEvent.KEYCODE_DPAD_DOWN);
    waitFor("Remote non-touch mode and valid guide selection established before fullscreen",5000,()->query(()->!activity.list.isInTouchMode()&&activity.list.hasFocus()&&activity.list.getSelectedItemPosition()>=0));
    ui(()->mark("Remote baseline: touch="+activity.list.isInTouchMode()+", selection="+activity.list.getSelectedItemPosition()));
    for(int cycle=1;cycle<=2;cycle++){
     final int n=cycle;
     long before=position(), beforeRendered=rendered();
     ui(()->{activity.toggle();assertTrue("Actual fullscreen opened",activity.full);});
     mark("Fullscreen cycle "+cycle+" start, position="+before+", rendered="+beforeRendered);
     long started=SystemClock.elapsedRealtime();
     // Actual sustained viewing: sample repeatedly for 30 seconds; no artificial
     // guide collapse is induced and no player/stream state is replaced.
     while(SystemClock.elapsedRealtime()-started<30000){
      SystemClock.sleep(1000);
      assertSameActive();
      assertTrue("Fullscreen stays active",query(()->activity.full));
      assertTrue("Sustained active playback",healthy());
     }
     assertTrue("Fullscreen timeline progressed ≥25 seconds",position()-before>=25000);
     assertTrue("Rendered video progressed",rendered()>beforeRendered+50);
     mark("Fullscreen cycle "+cycle+" sustained "+(SystemClock.elapsedRealtime()-started)+"ms, position="+position()+", rendered="+rendered());
     key(android.view.KeyEvent.KEYCODE_BACK);
     waitFor("Back cycle "+cycle+" restores measured guide and preview",8000,()->query(()->!activity.full&&activity.side.isShown()&&activity.side.getHeight()>0&&activity.list.isShown()&&activity.guideHeader.isShown()&&activity.view.isShown()&&activity.visible.size()>=2&&activity.list.hasFocus()));
     assertSameActive();
     ui(()->mark("After Back measured: touch="+activity.list.isInTouchMode()+", selection="+activity.list.getSelectedItemPosition()+", count="+activity.list.getCount()));
     // Measured pane may precede ListView's asynchronous selection/layout.
     // Wait for non-touch remote focus and its real selected row, no artificial selection.
     waitFor("Back restores valid non-touch guide selection",4000,()->query(()->!activity.list.isInTouchMode()&&activity.list.hasFocus()&&activity.list.getSelectedItemPosition()>=0));
     AtomicInteger selection=new AtomicInteger();ui(()->selection.set(activity.list.getSelectedItemPosition()));
     assertTrue("Guide has a navigable selection",selection.get()>=0);
     // If the playing row is last, move Up first and Down back instead.
     boolean downFirst=query(()->selection.get()<activity.list.getCount()-1);
     key(downFirst?android.view.KeyEvent.KEYCODE_DPAD_DOWN:android.view.KeyEvent.KEYCODE_DPAD_UP);
     waitFor("Actual remote direction moves guide selection",4000,()->query(()->activity.list.getSelectedItemPosition()!=selection.get()));
     assertSameActive();
     key(downFirst?android.view.KeyEvent.KEYCODE_DPAD_UP:android.view.KeyEvent.KEYCODE_DPAD_DOWN);
     waitFor("Actual reverse remote direction returns guide selection",4000,()->query(()->activity.list.getSelectedItemPosition()==selection.get()));
     assertSameActive();
     long resumed=position(), r=rendered();
     waitFor("Back cycle "+cycle+" same stream advances decoded video",5000,()->healthy()&&position()-resumed>=500&&rendered()>r);
     mark("Cycle "+cycle+" PASS: guide rows/header/preview restored, remote down/up usable, same player/channel and rendered timeline progressed");
    }
    assertEquals("No player error",0,errors.get());
    assertEquals("No alternate requested",0,hls.distractorRequests.get());
    assertNull(hls.serverFailure.get());
    mark("PASS: two 30s live fullscreen cycles, remote Back restored full guide and focus navigation, identical active player/channel and progressing video.");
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
  private final byte[][] video=new byte[80][];
  private final long started=SystemClock.elapsedRealtime();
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
   int n=Math.min(video.length,10+(int)((SystemClock.elapsedRealtime()-started)/2000L));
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
     if(idx>=Math.min(video.length,10+(int)((SystemClock.elapsedRealtime()-started)/2000L))){reply(s,404,"text/plain",new byte[0],0,head);return;}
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
