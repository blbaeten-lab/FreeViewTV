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
public final class MediaSearch4369Instrumentation {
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
   status.set("player="+(activity.player!=null?activity.player.getPlaybackState():-1)+", playing="+(activity.player!=null&&activity.player.isPlaying())+
     ", frames="+frames.get()+", errors="+errors.get()+", status="+activity.status.getText()+
     ", pending="+activity.recoveryPending117+", recovery="+activity.lastInterruption111+", section="+activity.section+", query="+activity.query+", field="+activity.searchBox.getText()+", results="+activity.visible.size()+", channels="+activity.channels.size()+", saved="+activity.saved58.size()+", names="+activity.visible.stream().map(c->c.name).collect(java.util.stream.Collectors.joining("|")));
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
 private MainActivity.Channel fixture(String name,String url,String group,String kind){
  MainActivity.Channel c=new MainActivity.Channel(name,url,group);c.kind128=kind;c.id=name;c.provider="Local validation";return c;
 }
 private boolean textPresent(String text){
  android.view.accessibility.AccessibilityNodeInfo root=instrumentation.getUiAutomation().getRootInActiveWindow();
  if(root==null)return false;
  for(android.view.accessibility.AccessibilityNodeInfo n:root.findAccessibilityNodeInfosByText(text))if(n.isVisibleToUser()&&n.getText()!=null&&text.equals(n.getText().toString()))return true;
  return false;
 }
 private void clickText(String text){
  waitFor("Visible dialog action "+text,7000,()->textPresent(text));
  android.view.accessibility.AccessibilityNodeInfo root=instrumentation.getUiAutomation().getRootInActiveWindow();
  for(android.view.accessibility.AccessibilityNodeInfo n:root.findAccessibilityNodeInfosByText(text)){
   if(!n.isVisibleToUser()||n.getText()==null||!text.equals(n.getText().toString()))continue;
   for(android.view.accessibility.AccessibilityNodeInfo p=n;p!=null;p=p.getParent())if(p.isClickable()&&p.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))return;
  }
  fail("Actual dialog action not clickable: "+text);
 }
 private boolean restored(String section,String term,int count){
  return query(()->section.equals(activity.section)&&!activity.full&&!activity.homeOpen&&!activity.editingSearch462&&
    term.equals(activity.query)&&term.contentEquals(activity.searchBox.getText())&&activity.searchBox.isShown()&&
    activity.searchBox.getWidth()>0&&activity.searchBox.getHeight()>0&&activity.searchBox.isFocusable()&&
    activity.navBar.isShown()&&activity.library.isShown()&&activity.library.getCount()==count&&activity.visible.size()==count);
 }
 private void searchAndChoose(String section,String term,String expectedName,boolean submit) {
  ui(()->activity.openSection(section));
  waitFor(section+" initial local titles rendered",6000,()->query(()->activity.library.getCount()==3));
  ui(()->{activity.showSearch71();activity.searchBox.setText(term);if(submit)activity.closeSearch462(true);});
  waitFor(section+" search filtered to two matching titles",10000,()->query(()->term.equals(activity.query)&&activity.library.getCount()==2&&activity.visible.get(0).name.startsWith(expectedName)));
  ui(()->{
   assertTrue(activity.library.isShown());assertTrue(activity.library.requestFocus());
   // Select real first displayed matching tile via the grid's click listener.
   // No direct showTitle invocation; results must actually be filtered.
   activity.library.setSelection(0);
  });
  waitFor("Filtered tile rendered",5000,()->query(()->activity.library.getChildCount()>0&&activity.library.getFirstVisiblePosition()==0));
  ui(()->assertTrue(activity.library.performItemClick(activity.library.getChildAt(0),0,activity.library.getItemIdAtPosition(0))));
 }
 private void awaitPlayback(String title){
  waitFor(title+" production playback and fullscreen",25000,()->query(()->activity.full&&activity.player!=null&&activity.current!=null&&activity.current.name.startsWith(title)&&activity.player.isPlaying()&&activity.rendered3689(activity.player)>0));
  ui(()->{engine=activity.player;selected=activity.current;assertNull(engine.getPlayerError());});
  long p=position(), r=rendered();
  waitFor(title+" real decoded video and position progress",6000,()->query(()->activity.player==engine&&activity.current==selected&&engine.isPlaying()&&engine.getPlayerError()==null)&&position()-p>=1200&&rendered()>r);
  mark(title+" actual fullscreen video pos="+position()+", rendered="+rendered());
 }
 private void backAndVerify(String section,String term){
  key(android.view.KeyEvent.KEYCODE_BACK);
  waitFor(section+" Back restored search field, term and filtered grid",10000,()->restored(section,term,2));
  waitFor(section+" back released VOD playback",6000,()->query(()->activity.player==null));
  waitFor(section+" poster focus regained",4000,()->query(()->activity.library.hasFocus()&&!activity.library.isInTouchMode()&&activity.library.getSelectedItemPosition()>=0));
  // The header's real search action remains usable. Opening search must not
  // clear the previous term; cancel must restore that same result set.
  ui(()->{assertTrue(activity.searchBox.performClick());});
  waitFor(section+" same search control opens editor",5000,()->query(()->activity.editingSearch462&&term.contentEquals(activity.searchBox.getText())));
  ui(()->activity.closeSearch462(false));
  waitFor(section+" search cancel keeps original result set",5000,()->restored(section,term,2));
  mark(section+" PASS: Back restored visible usable search, exact term, two results and poster focus");
 }
 @Test public void movieAndSeriesSearchPlaybackBack() throws Exception{
  try(LocalHls hls=new LocalHls(instrumentation.getContext().getAssets())){
   ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class);
   boolean succeeded=false;
   try{
    scenario.onActivity(a->activity=a);
    ui(()->{
     Configuration tv=new Configuration(activity.getResources().getConfiguration());tv.uiMode=(tv.uiMode&~Configuration.UI_MODE_TYPE_MASK)|Configuration.UI_MODE_TYPE_TELEVISION;
     activity.getResources().updateConfiguration(tv,activity.getResources().getDisplayMetrics());assertTrue(activity.television());
     activity.stopPlayback3328(false);activity.foreground110=true;
     activity.getPreferences(0).edit().putBoolean("autoTrailer3393",false).putBoolean("autoBuffer505",false).putBoolean("nativeDefault4237",false).apply();
     activity.saved58.clear();activity.channels.clear();
     ArrayList<MainActivity.Channel> fixtureRows=new ArrayList<>();
     String url=hls.url();
     fixtureRows.add(fixture("Alpha Movie First",url+"?title=movie-first","Free Movies","vod"));
     fixtureRows.add(fixture("Alpha Movie Second",url+"?title=movie-second","Free Movies","vod"));
     fixtureRows.add(fixture("Unrelated Movie",url+"?title=movie-unrelated","Free Movies","vod"));
     fixtureRows.add(fixture("Alpha Series First S01E01",url+"?title=series-first1","Free Series","series"));
     fixtureRows.add(fixture("Alpha Series First S01E02",url+"?title=series-first2","Free Series","series"));
     fixtureRows.add(fixture("Alpha Series Second S01E01",url+"?title=series-second","Free Series","series"));
     fixtureRows.add(fixture("Unrelated Series S01E01",url+"?title=series-unrelated","Free Series","series"));
     StringBuilder localPlaylist=new StringBuilder("#EXTM3U\n");
     for(MainActivity.Channel row:fixtureRows)localPlaylist.append("#EXTINF:-1 group-title=\"").append(row.group).append("\",").append(row.name).append("\n").append(row.url).append("\n");
     activity.storePlaylist58(url+"?playlist=synthetic","Local authorized synthetic fixture",localPlaylist.toString(),fixtureRows,null);
     mark("Saved fixture entries="+activity.saved58.size()+", channel rows="+activity.channels.size());
    });
    // Real remote non-touch state. Search while typing first, just as Fire TV.
    waitFor("Saved local fixture and index ready",6000,()->query(()->activity.saved58.size()==1&&activity.channels.size()==7&&activity.localMedia3334!=null));
    key(android.view.KeyEvent.KEYCODE_DPAD_DOWN);
    searchAndChoose("Free Movies","Alpha Movie","Alpha Movie First",false);
    waitFor("Movie detail visible",6000,()->textPresent("Play movie"));
    // Back from details alone, before any playback.
    key(android.view.KeyEvent.KEYCODE_BACK);
    waitFor("Movie detail Back preserved search and results",6000,()->restored("Free Movies","Alpha Movie",2));
    ui(()->{activity.library.setSelection(0);assertTrue(activity.library.performItemClick(activity.library.getChildAt(0),0,0));});
    clickText("Play movie");awaitPlayback("Alpha Movie First");
    backAndVerify("Free Movies","Alpha Movie");
    // Series uses explicit submitted search then actual series collection, season and episode detail.
    searchAndChoose("Free Series","Alpha Series","Alpha Series First",true);
    clickText("Episodes");clickText("Browse seasons");
    waitFor("Actual season and episode screen",6000,()->textPresent("Seasons & episodes"));
    key(android.view.KeyEvent.KEYCODE_DPAD_RIGHT);key(android.view.KeyEvent.KEYCODE_DPAD_CENTER);
    clickText("Play episode");awaitPlayback("Alpha Series First");
    backAndVerify("Free Series","Alpha Series");
    assertNull(hls.serverFailure.get());assertTrue(hls.segments.get()>0);
    mark("PASS: native movie and TV series search survives detail and actual playback Back; search reopens with retained results.");
    succeeded=true;
   }catch(Exception|AssertionError e){mark("Test result exception: "+e);dumpRelevantThreads("test failed");throw e;}
   finally {
    if(!mainUnresponsive)try{ui(()->{activity.stopPlayback3328(false);activity.finish();});}catch(Throwable e){if(succeeded)throw new AssertionError(e);}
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
   int n=20;
   StringBuilder b=new StringBuilder("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:0\n");
   for(int k=0;k<n;k++)b.append("#EXTINF:2.000000,\n").append(String.format(Locale.ROOT,"segment-%02d.ts\n",k));
   return b.append("#EXT-X-ENDLIST\n").toString().getBytes(StandardCharsets.US_ASCII);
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
     if(idx>=20){reply(s,404,"text/plain",new byte[0],0,head);return;}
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
