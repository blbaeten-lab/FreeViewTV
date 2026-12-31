package com.freeview.tv.proprietary;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

public final class OriginalHevc4364R86Test {
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 static byte[] file(String name)throws Exception{return Files.readAllBytes(Path.of("tests/fixtures",name));}
 interface Action{void run()throws Exception;}
 static void reject(Action a)throws Exception{try{a.run();throw new AssertionError("expected rejection");}catch(IOException expected){}}
 static long bound(OriginalLiveHevcAv.Batch a){long n=0;for(var v:a.video().video())n+=6L*v.frame().width*v.frame().height;for(var f:a.audio())n+=2L*f.sampleCount();return n;}
 static void serve(HttpServer s,String path,byte[] data){s.createContext(path,e->{e.sendResponseHeaders(200,data.length);e.getResponseBody().write(data);e.close();});}
 public static void main(String[] args)throws Exception{
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  var cs=java.nio.charset.StandardCharsets.UTF_8;
  serve(server,"/list",("#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXT-X-MEDIA-SEQUENCE:20\n#EXTINF:0.8,\na.ts\n#EXTINF:0.8,\nb.ts\n#EXT-X-ENDLIST\n").getBytes(cs));
  serve(server,"/discontinuity",("#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXT-X-MEDIA-SEQUENCE:7\n#EXTINF:0.8,\nc.ts\n#EXT-X-DISCONTINUITY\n#EXTINF:1,\nd.ts\n#EXT-X-ENDLIST\n").getBytes(cs));
  serve(server,"/a.ts",file("hevc-r83-0.ts"));serve(server,"/b.ts",file("hevc-r83-1.ts"));
  serve(server,"/c.ts",file("hevc-r82-motion-aac.ts"));serve(server,"/d.ts",file("hevc-r82-weighted-aac.ts"));
  server.start();
  try(var source=OriginalLiveHevcAv.checkpointed(1,1024*1024,0,OriginalAac4363R12PcmStreamTest.books())){
   String url="http://127.0.0.1:"+server.getAddress().getPort();
   source.source(0,URI.create(url+"/list"),0);source.refresh(0);
   var a=source.next(0);var b=source.next(0);
   var tooSmall=new OriginalLivePresentation(0,bound(a)-1,false);
   reject(()->tooSmall.offer(a,0));check(tooSmall.queuedBytes()==0&&tooSmall.queuedEvents()==0,"oversized batch rejected atomically");
   var p=new OriginalLivePresentation(0,bound(a)+bound(b)-1,false);
   check(p.offer(a,0),"first accepted");long before=p.queuedBytes();int count=p.queuedEvents();
   check(!p.offer(b,0)&&p.queuedBytes()==before&&p.queuedEvents()==count,"atomic bounded admission");
   byte[] yuv=file("hevc-r83-video.yuv"),pcm;
   try(var in=new java.util.zip.GZIPInputStream(Files.newInputStream(Path.of("tests/fixtures/hevc-r83-audio.pcm.gz")))){pcm=in.readAllBytes();}
   int[] video={0},audio={0},resets={0};long[] last={-1},due={0};
   var sink=new OriginalLivePresentation.Sink(){
    void pts(long t){check(t>=last[0]&&t<=due[0],"due monotonic output");last[0]=t;}
    public void discontinuity(long t){pts(t);resets[0]++;}
    public void video(long t,OriginalMjpeg.Frame f){pts(t);int i=video[0]++;check(f.width==32&&f.height==32&&Arrays.equals(f.argb,OriginalVideoDecoder.i420(Arrays.copyOfRange(yuv,1536*i,1536*(i+1)),32,32,false)),"exact presentation pixels");}
    public void audio(long t,int r,int c,short[] samples){pts(t);check(r==48000&&c==2,"audio format");for(short v:samples){int i=audio[0]++*2;check(i+1<pcm.length&&v==(short)((pcm[i]&255)|((pcm[i+1]&255)<<8)),"exact audio");}}
   };
   p.play(0);due[0]=100000;check(p.pump(100000,3,sink)==3,"bounded first pump");
   check(p.offer(b,100000),"same batch admitted after space");p.finish(100000);
   check(p.synchronizeAudio(120000,150000)==142500,"bounded measured audio correction");
   p.pause(150000);long pos=p.positionUs(150000);check(p.pump(900000,64,sink)==0&&p.positionUs(900000)==pos,"pause freezes");
   p.play(900000);
   for(long now=900000;now<=4000000&&!p.ended(now);now+=50000){
    due[0]=p.positionUs(now);p.pump(now,11,sink);
   }
   check(p.ended(4000000)&&p.queuedBytes()==0&&video[0]==8&&audio[0]==pcm.length/2&&resets[0]==1,"continuous full exact A/V");
   // Starvation freezes at last decoded duration; new batch resumes without a wall clock jump.
   var starving=new OriginalLivePresentation(0,2*1024*1024,false);
   var discard=new OriginalLivePresentation.Sink(){public void discontinuity(long t){}public void video(long t,OriginalMjpeg.Frame f){}public void audio(long t,int r,int c,short[] x){}};
   check(starving.offer(a,0),"starving first");starving.play(0);while(starving.queuedEvents()>0)starving.pump(2000000,64,discard);
   long stopped=starving.positionUs(2000000);check(starving.positionUs(9000000)==stopped,"underflow freezes");
   check(starving.offer(b,9000000),"resume after delayed next batch");check(starving.positionUs(9000000)==stopped,"no jump on recovery");
   // Real discontinuity: original P at 32x32 then weighted reordered P/B at 64x64.
   source.source(0,URI.create(url+"/discontinuity"),0);source.refresh(0);var c=source.next(0);var d=source.next(0);
   var disc=new OriginalLivePresentation(0,4*1024*1024,false);
   check(disc.offer(c,0)&&disc.offer(d,0),"explicit reset accepts resolution change and raw PTS restart");disc.finish(0);disc.play(0);
   long[] prev={-1};int[] pics={0},marks={0};long[] mark={-1};
   byte[] y1=file("hevc-r76-motion.yuv"),y2=file("hevc-r81-weighted-b.yuv");
   var discSink=new OriginalLivePresentation.Sink(){
    void pts(long t){check(t>=prev[0],"rebased discontinuity monotonic");prev[0]=t;}
    public void discontinuity(long t){pts(t);marks[0]++;mark[0]=t;}
    public void video(long t,OriginalMjpeg.Frame f){pts(t);int i=pics[0]++;int n=i<4?1536:6144,j=i<4?i:i-4;byte[] data=i<4?y1:y2;int wh=i<4?32:64;check(f.width==wh&&f.height==wh&&t>=mark[0]&&Arrays.equals(f.argb,OriginalVideoDecoder.i420(Arrays.copyOfRange(data,j*n,(j+1)*n),wh,wh,false)),"discontinuous exact image");}
    public void audio(long t,int r,int cc,short[] x){pts(t);}
   };
   while(disc.queuedEvents()>0)disc.pump(4000000,15,discSink);
   check(pics[0]==9&&marks[0]==2&&disc.ended(4000000),"both epochs drained");
   disc.reset(4000000);check(disc.offer(c,4000000),"reset source");disc.play(4000000);
   reject(()->disc.pump(4000000,1,new OriginalLivePresentation.Sink(){public void discontinuity(long t){throw new IllegalStateException("sink failure");}public void video(long t,OriginalMjpeg.Frame f){}public void audio(long t,int r,int c,short[] x){}}));
   reject(()->disc.pump(4000000,1,discard));disc.reset(4000000);check(disc.offer(c,4000000),"recover after sink failure");
   System.out.println("PASS R86: exact timed HLS presentation of 8 continuous and 9 discontinuous pictures; "+pcm.length/2+" PCM samples, pause/recovery, bounded admission, reset and sink failure isolation.");
  }finally{server.stop(0);}
 }
}
